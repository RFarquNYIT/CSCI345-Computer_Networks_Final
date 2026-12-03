package messenger;

import java.io.*;
import java.net.Socket;
import java.nio.file.*;
import java.util.Map;

/**
 * Handles one connected client. Each client gets its own handler thread.
 *
 * Wire format: simple pipe-delimited text commands.
 * MESSAGE|recipient|text
 * STATUS|status text
 * USERS
 * FILE|recipient|filename|byte-count followed by exactly byte-count raw bytes
 * QUIT
 */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private String username;
    private BufferedReader input;
    private BufferedWriter output;

    public ClientHandler(Socket socket) {
        this.socket = socket;
    }

    @Override
    public void run() {
        try {
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));

            if (!authenticate()) return;

            send("LOGIN_OK|Welcome, " + username);
            broadcastStatus(username, "ONLINE");

            String line;
            while ((line = input.readLine()) != null) {
                String[] parts = Protocol.split(line);
                switch (parts[0]) {
                    case Protocol.MESSAGE -> handleMessage(parts);
                    case Protocol.STATUS -> handleStatus(parts);
                    case Protocol.USERS -> sendOnlineUsers();
                    case Protocol.FILE -> handleFile(parts);
                    case Protocol.QUIT -> { return; }
                    default -> send("ERROR|Unknown command");
                }
            }
        } catch (IOException e) {
            System.err.println("Client connection ended: " + e.getMessage());
        } finally {
            disconnect();
        }
    }

    private boolean authenticate() throws IOException {
        send("AUTH_REQUIRED");
        String line = input.readLine();
        if (line == null) return false;

        String[] parts = Protocol.split(line);
        if (parts.length != 3 || !Protocol.LOGIN.equals(parts[0])) {
            send("LOGIN_FAILED|Expected LOGIN|username|password");
            return false;
        }

        String suppliedUser = parts[1];
        String suppliedPassword = parts[2];
        String expectedPassword = MessengerServer.ACCOUNTS.get(suppliedUser);

        if (expectedPassword == null || !expectedPassword.equals(suppliedPassword)
                || MessengerServer.ONLINE.containsKey(suppliedUser)) {
            send("LOGIN_FAILED|Invalid credentials or user already online");
            return false;
        }

        username = suppliedUser;
        MessengerServer.ONLINE.put(username, this);
        return true;
    }

    private void handleMessage(String[] parts) throws IOException {
        if (parts.length < 3) {
            send("ERROR|Usage: MESSAGE|recipient|text");
            return;
        }
        ClientHandler recipient = MessengerServer.ONLINE.get(parts[1]);
        if (recipient == null) {
            send("ERROR|Recipient is not online");
            return;
        }
        recipient.send("MESSAGE|" + username + "|" + parts[2]);
        send("INFO|Message sent");
    }

    private void handleStatus(String[] parts) throws IOException {
        if (parts.length < 2) return;
        String status = parts[1];
        broadcastStatus(username, status);
        send("INFO|Status updated");
    }

    private void sendOnlineUsers() throws IOException {
        StringBuilder list = new StringBuilder("USERS");
        for (Map.Entry<String, ClientHandler> entry : MessengerServer.ONLINE.entrySet()) {
            list.append('|').append(entry.getKey());
        }
        send(list.toString());
    }

    /** Starter file-transfer path; binary framing is not yet implemented. */
    private void handleFile(String[] parts) throws IOException {
        if (parts.length != 4) {
            send("ERROR|Usage: FILE|recipient|filename|byte-count");
            return;
        }
        String recipient = parts[1];
        String filename = Paths.get(parts[2]).getFileName().toString();
        long size;
        try {
            size = Long.parseLong(parts[3]);
        } catch (NumberFormatException e) {
            send("ERROR|Invalid file size");
            return;
        }
        if (size < 0 || size > 50_000_000L) {
            send("ERROR|File size must be between 0 and 50 MB");
            return;
        }
        if (!MessengerServer.ONLINE.containsKey(recipient)) {
            send("ERROR|Recipient is not online");
            return;
        }
        Path directory = Paths.get("received-files");
        Files.createDirectories(directory);
        Path destination = directory.resolve(username + "_" + filename);
        // TODO: implement binary framing and forwarding to recipient.
        send("ERROR|File transfer scaffold: binary framing must be completed before use");
    }

    private void broadcastStatus(String user, String status) {
        String event = "STATUS|" + user + "|" + status;
        for (ClientHandler handler : MessengerServer.ONLINE.values()) {
            try { handler.send(event); } catch (IOException ignored) {}
        }
        System.out.println(user + " is " + status);
    }

    private synchronized void send(String message) throws IOException {
        output.write(message);
        output.newLine();
        output.flush();
    }

    private void disconnect() {
        if (username != null) {
            MessengerServer.ONLINE.remove(username, this);
            broadcastStatus(username, "OFFLINE");
        }
        try { socket.close(); } catch (IOException ignored) {}
    }
}
