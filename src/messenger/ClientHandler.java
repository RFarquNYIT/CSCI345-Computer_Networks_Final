package messenger;

import java.io.*;
import java.net.Socket;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;

/** One authenticated client connection; handles text commands and chunked file forwarding. */
public class ClientHandler implements Runnable {
    private static final long MAX_FILE_SIZE = 50_000_000L;
    private static final int MAX_CHUNK_CHARS = 48_000;

    private final Socket socket;
    private String username;
    private BufferedReader input;
    private BufferedWriter output;
    private IncomingTransfer transfer;

    private static final class IncomingTransfer {
        final String id, recipient, filename;
        final long expectedBytes;
        long receivedBytes;
        IncomingTransfer(String id, String recipient, String filename, long expectedBytes) {
            this.id=id; this.recipient=recipient; this.filename=filename; this.expectedBytes=expectedBytes;
        }
    }

    public ClientHandler(Socket socket) { this.socket = socket; }

    @Override public void run() {
        try {
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
            if (!authenticate()) return;
            send("LOGIN_OK|Welcome, " + username);
            broadcastStatus(username, "ONLINE");
            String line;
            while ((line=input.readLine())!=null) {
                String[] p=Protocol.split(line);
                switch (p[0]) {
                    case Protocol.MESSAGE -> handleMessage(p);
                    case Protocol.STATUS -> handleStatus(p);
                    case Protocol.USERS -> { sendOnlineUsers(); sendMyGroups(); }
                    case "GROUP_CREATE" -> createGroup(p);
                    case "GROUP_MESSAGE" -> handleGroupMessage(p);
                    case "FILE_BEGIN" -> beginFile(p);
                    case "FILE_CHUNK" -> forwardChunk(p);
                    case "FILE_END" -> endFile(p);
                    case Protocol.QUIT -> { return; }
                    default -> send("ERROR|Unknown command");
                }
            }
        } catch (IOException e) {
            System.err.println("Client connection ended: " + e.getMessage());
        } finally { transfer=null; disconnect(); }
    }

    private boolean authenticate() throws IOException {
        send("AUTH_REQUIRED");
        String line=input.readLine();
        if(line==null) return false;
        String[] p=Protocol.split(line);
        if(p.length!=3 || !Protocol.LOGIN.equals(p[0])) { send("LOGIN_FAILED|Expected LOGIN|username|password"); return false; }
        if ("REGISTER".equals(p[0])) {
            if (p.length != 3 || !p[1].matches("[A-Za-z0-9_]{3,20}") || p[2].length() < 4) {
                send("LOGIN_FAILED|Username must be 3-20 letters, numbers or underscores; password needs 4 characters"); return false;
            }
            if (MessengerServer.ACCOUNTS.putIfAbsent(p[1], p[2]) != null) {
                send("LOGIN_FAILED|Username already exists"); return false;
            }
            username = p[1];
            MessengerServer.ONLINE.put(username, this);
            MessengerServer.STATUSES.put(username, "Available");
            send("LOGIN_OK|Account created");
            broadcastStatus(username, "Available");
            return true;
        }
        if (p.length != 3 || !Protocol.LOGIN.equals(p[0])) {
            send("LOGIN_FAILED|Expected LOGIN|username|password"); return false;
        }
        String expected=MessengerServer.ACCOUNTS.get(p[1]);
        if(expected==null || !expected.equals(p[2]) || MessengerServer.ONLINE.containsKey(p[1])) {
            send("LOGIN_FAILED|Invalid credentials or user already online"); return false;
        }
        username=p[1]; MessengerServer.ONLINE.put(username,this);
        MessengerServer.STATUSES.put(username, "Available");
        return true;
    }

    private void handleMessage(String[] p) throws IOException {
        if(p.length<3){send("ERROR|Usage: MESSAGE|recipient|text");return;}
        ClientHandler to=MessengerServer.ONLINE.get(p[1]);
        if(to==null){send("ERROR|Recipient is not online");return;}
        to.send("MESSAGE|"+username+"|"+p[2]); send("INFO|Message sent");
    }
    private void handleStatus(String[] p) throws IOException {
        if (p.length < 2) return;
        String status = p[1].trim();
        if (!status.matches("[A-Za-z ]{2,20}")) { send("ERROR|Invalid status"); return; }
        MessengerServer.STATUSES.put(username, status);
        broadcastStatus(username, status);
        send("INFO|Status updated");
    }
    private void sendOnlineUsers() throws IOException {
        StringBuilder s = new StringBuilder("USERS");
        for (String name : MessengerServer.ONLINE.keySet())
            s.append('|').append(name).append('~').append(MessengerServer.STATUSES.getOrDefault(name, "Available"));
        send(s.toString());
    }
    private void createGroup(String[] p) throws IOException {
        if (p.length != 3) { send("ERROR|Usage: GROUP_CREATE|name|user1,user2"); return; }
        String name = p[1].trim();
        if (!name.matches("[A-Za-z0-9 _-]{2,30}")) { send("ERROR|Group name must be 2-30 characters"); return; }
        java.util.Set<String> members = java.util.concurrent.ConcurrentHashMap.newKeySet();
        members.add(username);
        if (!p[2].isBlank()) for (String item : p[2].split(",")) {
            String member = item.trim();
            if (member.isEmpty()) continue;
            if (!MessengerServer.ACCOUNTS.containsKey(member)) { send("ERROR|Unknown account: " + member); return; }
            members.add(member);
        }
        String key = name.toLowerCase(java.util.Locale.ROOT);
        if (MessengerServer.GROUPS.putIfAbsent(key, members) != null) { send("ERROR|Group already exists"); return; }
        for (String member : members) {
            ClientHandler client = MessengerServer.ONLINE.get(member);
            if (client != null) { client.send("GROUP_CREATED|" + name); client.sendMyGroups(); }
        }
    }
    private void handleGroupMessage(String[] p) throws IOException {
        if (p.length < 3) { send("ERROR|Usage: GROUP_MESSAGE|name|message"); return; }
        java.util.Set<String> members = MessengerServer.GROUPS.get(p[1].toLowerCase(java.util.Locale.ROOT));
        if (members == null || !members.contains(username)) { send("ERROR|Not a member of that group"); return; }
        for (String member : members) {
            ClientHandler client = MessengerServer.ONLINE.get(member);
            if (client != null) client.send("GROUP_MESSAGE|" + p[1] + "|" + username + "|" + p[2]);
        }
    }
    private void sendMyGroups() throws IOException {
        StringBuilder result = new StringBuilder("GROUPS");
        for (Map.Entry<String, java.util.Set<String>> entry : MessengerServer.GROUPS.entrySet())
            if (entry.getValue().contains(username)) result.append('|').append(entry.getKey());
        send(result.toString());
    }

    // Protocol: FILE_BEGIN|recipient|transferId|filename|size
    private void beginFile(String[] p) throws IOException {
        if(transfer!=null){send("ERROR|A file transfer is already active");return;}
        if(p.length!=5){send("ERROR|Malformed FILE_BEGIN");return;}
        ClientHandler recipient=MessengerServer.ONLINE.get(p[1]);
        if(recipient==null){send("ERROR|Recipient is not online");return;}
        long size;
        try{size=Long.parseLong(p[4]);}catch(NumberFormatException e){send("ERROR|Invalid file size");return;}
        if(size<0||size>MAX_FILE_SIZE){send("ERROR|File size must be between 0 and 50 MB");return;}
        String filename=Paths.get(p[3]).getFileName().toString().replace("|","_");
        transfer=new IncomingTransfer(p[2],p[1],filename,size);
        recipient.send("FILE_BEGIN|"+username+"|"+p[2]+"|"+filename+"|"+size);
        send("FILE_ACCEPTED|"+p[2]);
    }

    // Chunks are base64 line records, so text buffering never consumes binary payload bytes.
    private void forwardChunk(String[] p) throws IOException {
        if(p.length!=3||transfer==null||!transfer.id.equals(p[1])){send("ERROR|Unexpected file chunk");return;}
        int decodedLength;
        try{decodedLength=java.util.Base64.getDecoder().decode(p[2]).length;}
        catch(IllegalArgumentException e){send("ERROR|Invalid base64 file chunk");return;}
        if(decodedLength>MAX_CHUNK_CHARS||transfer.receivedBytes+decodedLength>transfer.expectedBytes){
            send("ERROR|File chunk exceeds declared size"); transfer=null; return;
        }
        ClientHandler recipient=MessengerServer.ONLINE.get(transfer.recipient);
        if(recipient==null){send("ERROR|Recipient disconnected");transfer=null;return;}
        recipient.send("FILE_CHUNK|"+transfer.id+"|"+p[2]);
        transfer.receivedBytes+=decodedLength;
    }

    private void endFile(String[] p) throws IOException {
        if(p.length!=2||transfer==null||!transfer.id.equals(p[1])){send("ERROR|Unexpected FILE_END");return;}
        IncomingTransfer done=transfer; transfer=null;
        ClientHandler recipient=MessengerServer.ONLINE.get(done.recipient);
        if(recipient==null){send("ERROR|Recipient disconnected");return;}
        if(done.receivedBytes!=done.expectedBytes){
            recipient.send("FILE_ABORT|"+done.id+"|Incomplete transfer");
            send("ERROR|File size did not match declared size");return;
        }
        recipient.send("FILE_END|"+done.id);
        send("FILE_SENT|"+done.id+"|"+done.filename);
    }

    private void broadcastStatus(String user,String status){
        String event="STATUS|"+user+"|"+status;
        for(ClientHandler h:MessengerServer.ONLINE.values())try{h.send(event);}catch(IOException ignored){}
        System.out.println(user+" is "+status);
    }
    private synchronized void send(String message)throws IOException{output.write(message);output.newLine();output.flush();}
    private void disconnect(){
        if(username!=null){MessengerServer.ONLINE.remove(username,this); MessengerServer.STATUSES.remove(username); broadcastStatus(username,"Offline");}
        try{socket.close();}catch(IOException ignored){}
    }
}