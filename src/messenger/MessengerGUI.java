package messenger;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Simple Swing interface for the Instant Messenger framework.
 * The GUI uses the same line-based TCP protocol as MessengerClient.
 * Run MessengerServer first, then launch this class for each user.
 */
public class MessengerGUI {
    private final String host;
    private Socket socket;
    private BufferedReader serverInput;
    private BufferedWriter serverOutput;
    private String username;

    private JFrame chatFrame;
    private JTextArea conversationArea;
    private JTextField messageField;
    private DefaultListModel<String> usersModel;
    private JList<String> usersList;
    private final Map<String, ByteArrayOutputStream> incomingFiles = new HashMap<>();
    private final Map<String, String> incomingNames = new HashMap<>();

    public MessengerGUI(String host) {
        this.host = host;
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        SwingUtilities.invokeLater(() -> new MessengerGUI(host).showLogin());
    }

    /** Show a small login dialog and connect after credentials are entered. */
    private void showLogin() {
        JTextField userField = new JTextField(16);
        JPasswordField passwordField = new JPasswordField(16);
        JPanel panel = new JPanel(new GridLayout(0, 2, 8, 8));
        panel.add(new JLabel("Username:"));
        panel.add(userField);
        panel.add(new JLabel("Password:"));
        panel.add(passwordField);

        Object[] choices = {"Sign In", "Create Account", "Cancel"};
        int result = JOptionPane.showOptionDialog(null, panel, "Instant Messenger Login",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
        if (result == 2 || result == JOptionPane.CLOSED_OPTION) return;

        String suppliedUser = userField.getText().trim();
        String suppliedPassword = new String(passwordField.getPassword());
        if (suppliedUser.isEmpty() || suppliedPassword.isEmpty()) {
            JOptionPane.showMessageDialog(null, "Enter both username and password.",
                    "Missing information", JOptionPane.WARNING_MESSAGE);
            showLogin();
            return;
        }

        try {
            if (result == 1) connectAndRegister(suppliedUser, suppliedPassword);
            else connectAndLogin(suppliedUser, suppliedPassword);
            showChatWindow();
            startServerListener();
            sendCommand("USERS");
        } catch (IOException ex) {
            closeConnection();
            JOptionPane.showMessageDialog(null, "Could not log in: " + ex.getMessage(),
                    "Connection error", JOptionPane.ERROR_MESSAGE);
            showLogin();
        }
    }

    private void openConnection() throws IOException {
        socket = new Socket(host, MessengerServer.PORT);
        serverInput = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        serverOutput = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        String greeting = serverInput.readLine();
        if (!"AUTH_REQUIRED".equals(greeting)) throw new IOException("Unexpected server response: " + greeting);
    }

    private void connectAndRegister(String user, String password) throws IOException {
        openConnection();
        sendCommand("REGISTER|" + user + "|" + password);
        String response = serverInput.readLine();
        if (response == null || !response.startsWith("LOGIN_OK"))
            throw new IOException(response == null ? "Server closed connection" : response);
        username = user;
    }

    /** Establish TCP connection and complete the server's login exchange. */
    private void connectAndLogin(String user, String password) throws IOException {
        openConnection();
        sendCommand("LOGIN|" + user + "|" + password);
        String response = serverInput.readLine();
        if (response == null || !response.startsWith("LOGIN_OK")) {
            throw new IOException(response == null ? "Server closed the connection" : response);
        }
        username = user;
    }

    /** Build the main chat window using standard Swing layout managers. */
    private void showChatWindow() {
        chatFrame = new JFrame("Instant Messenger — " + username);
        chatFrame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        chatFrame.setSize(720, 460);
        chatFrame.setLocationRelativeTo(null);

        conversationArea = new JTextArea();
        conversationArea.setEditable(false);
        conversationArea.setLineWrap(true);
        conversationArea.setWrapStyleWord(true);
        conversationArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        JScrollPane conversationScroll = new JScrollPane(conversationArea);

        usersModel = new DefaultListModel<>();
        usersList = new JList<>(usersModel);
        usersList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane usersScroll = new JScrollPane(usersList);
        usersScroll.setPreferredSize(new Dimension(150, 0));

        messageField = new JTextField();
        JButton sendButton = new JButton("Send");
        JButton fileButton = new JButton("Send File");
        JButton groupButton = new JButton("Create Group");
        JPanel composePanel = new JPanel(new BorderLayout(8, 0));
        composePanel.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        composePanel.add(messageField, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(groupButton); actions.add(fileButton); actions.add(sendButton);
        composePanel.add(actions, BorderLayout.EAST);

        JPanel chatPanel = new JPanel(new BorderLayout());
        chatPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        chatPanel.add(conversationScroll, BorderLayout.CENTER);
        chatPanel.add(composePanel, BorderLayout.SOUTH);

        JPanel usersPanel = new JPanel(new BorderLayout(0, 6));
        usersPanel.setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 10));
        usersPanel.add(new JLabel("Online users"), BorderLayout.NORTH);
        usersPanel.add(usersScroll, BorderLayout.CENTER);

        chatFrame.add(chatPanel, BorderLayout.CENTER);
        chatFrame.add(usersPanel, BorderLayout.EAST);

        // Selecting a user fills in the recipient field for convenient messaging.
        usersList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                String selected = usersList.getSelectedValue();
                if (selected != null && selected.startsWith("#")) {
                    messageField.setText("/gmsg " + selected.substring(1) + " ");
                    messageField.requestFocusInWindow();
                    messageField.setCaretPosition(messageField.getText().length());
                } else if (selected != null && !selected.equals(username)) {
                    String recipient = selected.split(" \\[")[0];
                    messageField.setText("/msg " + recipient + " ");
                    messageField.requestFocusInWindow();
                    messageField.setCaretPosition(messageField.getText().length());
                }
            }
        });

        sendButton.addActionListener(event -> sendFromInput());
        fileButton.addActionListener(event -> chooseAndSendFile());
        groupButton.addActionListener(event -> createGroupDialog());
        messageField.addActionListener(event -> sendFromInput());
        chatFrame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { disconnectAndClose(); }
        });

        chatFrame.setVisible(true);
        messageField.requestFocusInWindow();
        appendConversation("Connected as " + username + ". Select a user or type /msg username message.");
    }

    /** Translate simple UI commands into the server's existing protocol. */
    private void sendFromInput() {
        String text = messageField.getText().trim();
        if (text.isEmpty()) return;

        try {
            if (text.startsWith("/msg ")) {
                String[] pieces = text.split("\\s+", 3);
                if (pieces.length < 3 || pieces[2].isBlank()) {
                    appendConversation("Usage: /msg username message");
                } else {
                    sendCommand("MESSAGE|" + pieces[1] + "|" + pieces[2]);
                    appendConversation("You → " + pieces[1] + ": " + pieces[2]);
                }
            } else if (text.startsWith("/gmsg ")) {
                String[] pieces = text.split("\\s+", 3);
                if (pieces.length < 3) appendConversation("Usage: /gmsg group-name message");
                else sendCommand("GROUP_MESSAGE|" + pieces[1] + "|" + pieces[2]);
            } else if (text.equals("/users")) {
                sendCommand("USERS");
            } else if (text.startsWith("/status ")) {
                sendCommand("STATUS|" + text.substring(8));
            } else {
                appendConversation("Use /msg username message, /gmsg group-name message, /users, or /status text.");
            }
        } catch (IOException ex) {
            appendConversation("Could not send: " + ex.getMessage());
        }
        messageField.setText("");
    }

    /** Read server events on a background thread; update Swing only on its UI thread. */
    private void startServerListener() {
        Thread listener = new Thread(() -> {
            try {
                String line;
                while ((line = serverInput.readLine()) != null) {
                    final String event = line;
                    SwingUtilities.invokeLater(() -> handleServerEvent(event));
                }
            } catch (IOException ex) {
                SwingUtilities.invokeLater(() -> appendConversation("Disconnected from server."));
            }
        }, "swing-server-listener");
        listener.setDaemon(true);
        listener.start();
    }

    /** Display messages/status and refresh the online-users list. */
    private void handleServerEvent(String line) {
        String[] parts = Protocol.split(line);
        switch (parts[0]) {
            case "MESSAGE" -> {
                if (parts.length >= 3) appendConversation(parts[1] + ": " + parts[2]);
            }
            case "USERS" -> {
                usersModel.clear();
                for (int i = 1; i < parts.length; i++) {
                    String[] pair = parts[i].split("~", 2);
                    usersModel.addElement(pair[0] + " [" + (pair.length > 1 ? pair[1] : "Available") + "]");
                }
            }
            case "GROUPS" -> {
                for (int i = 1; i < parts.length; i++) {
                    String label = "#" + parts[i];
                    if (!usersModel.contains(label)) usersModel.addElement(label);
                }
            }
            case "GROUP_CREATED" -> appendConversation("Group created: " + parts[1]);
            case "GROUP_MESSAGE" -> {
                if (parts.length >= 4) appendConversation("[" + parts[1] + "] " + parts[2] + ": " + parts[3]);
            }
            case "STATUS" -> {
                if (parts.length >= 3) appendConversation(parts[1] + " is " + parts[2]);
                sendCommandQuietly("USERS"); // refresh list after online/offline changes
            }
            case "FILE_BEGIN" -> beginIncomingFile(parts);
            case "FILE_CHUNK" -> receiveFileChunk(parts);
            case "FILE_END" -> finishIncomingFile(parts);
            case "FILE_ABORT" -> abortIncomingFile(parts);
            case "FILE_SENT" -> appendConversation("File sent: " + (parts.length > 2 ? parts[2] : ""));
            case "INFO", "ERROR", "LOGIN_FAILED" -> appendConversation(parts.length > 1 ? parts[1] : line);
            default -> appendConversation(line);
        }
    }

    private void createGroupDialog() {
        JTextField name = new JTextField();
        JTextField members = new JTextField();
        JPanel panel = new JPanel(new GridLayout(0, 1, 5, 5));
        panel.add(new JLabel("Group name:")); panel.add(name);
        panel.add(new JLabel("Other usernames, comma-separated:")); panel.add(members);
        if (JOptionPane.showConfirmDialog(chatFrame, panel, "Create Group",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            try { sendCommand("GROUP_CREATE|" + name.getText().trim() + "|" + members.getText().trim()); }
            catch (IOException ex) { appendConversation("Could not create group: " + ex.getMessage()); }
        }
    }

    private void chooseAndSendFile() {
        String selected = usersList.getSelectedValue();
        String recipient = selected == null ? null : selected.split(" \\[")[0];
        if (recipient == null || recipient.startsWith("#") || recipient.equals(username)) {
            JOptionPane.showMessageDialog(chatFrame, "Select another online user first."); return;
        }
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(chatFrame) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        if (file.length() > 50_000_000L) {
            JOptionPane.showMessageDialog(chatFrame, "Maximum file size is 50 MB."); return;
        }
        String id = UUID.randomUUID().toString();
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            sendCommand("FILE_BEGIN|" + recipient + "|" + id + "|" + file.getName().replace("|", "_") + "|" + file.length());
            byte[] buffer = new byte[24_000]; int count;
            while ((count = in.read(buffer)) != -1) {
                String encoded = Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buffer, count));
                sendCommand("FILE_CHUNK|" + id + "|" + encoded);
            }
            sendCommand("FILE_END|" + id);
            appendConversation("Sending " + file.getName() + " to " + recipient + "...");
        } catch (IOException ex) { appendConversation("File transfer failed: " + ex.getMessage()); }
    }

    private void beginIncomingFile(String[] p) {
        if (p.length != 5) { appendConversation("Invalid incoming file header."); return; }
        try {
            long size = Long.parseLong(p[4]);
            if (size < 0 || size > 50_000_000L) throw new IOException("File exceeds size limit");
            incomingFiles.put(p[2], new ByteArrayOutputStream((int) size));
            incomingNames.put(p[2], p[1] + "_" + Paths.get(p[3]).getFileName());
            appendConversation("Receiving " + p[3] + " from " + p[1] + "...");
        } catch (Exception ex) { appendConversation("Could not receive file: " + ex.getMessage()); }
    }

    private void receiveFileChunk(String[] p) {
        if (p.length != 3) return;
        ByteArrayOutputStream out = incomingFiles.get(p[1]); if (out == null) return;
        try {
            byte[] bytes = Base64.getDecoder().decode(p[2]);
            if (out.size() + bytes.length > 50_000_000L) throw new IOException("File too large");
            out.write(bytes);
        } catch (IOException | IllegalArgumentException ex) {
            abortIncomingFile(new String[]{"FILE_ABORT", p[1], ex.getMessage()});
        }
    }

    private void finishIncomingFile(String[] p) {
        if (p.length != 2) return;
        ByteArrayOutputStream data = incomingFiles.remove(p[1]);
        String name = incomingNames.remove(p[1]); if (data == null || name == null) return;
        try {
            Path directory = Paths.get("received-files"); Files.createDirectories(directory);
            Path destination = directory.resolve(name).normalize();
            if (!destination.startsWith(directory.normalize())) throw new IOException("Invalid file name");
            Files.write(destination, data.toByteArray());
            appendConversation("File received and saved to " + destination.toAbsolutePath());
        } catch (IOException ex) { appendConversation("Could not save received file: " + ex.getMessage()); }
    }

    private void abortIncomingFile(String[] p) {
        if (p.length > 1) { incomingFiles.remove(p[1]); incomingNames.remove(p[1]); }
        appendConversation("File transfer aborted" + (p.length > 2 ? ": " + p[2] : "."));
    }

    private void appendConversation(String text) {
        if (conversationArea != null) {
            conversationArea.append(text + System.lineSeparator());
            conversationArea.setCaretPosition(conversationArea.getDocument().getLength());
        }
    }

    private synchronized void sendCommand(String command) throws IOException {
        serverOutput.write(command);
        serverOutput.newLine();
        serverOutput.flush();
    }

    private void sendCommandQuietly(String command) {
        try { sendCommand(command); } catch (IOException ignored) { }
    }

    private void disconnectAndClose() {
        sendCommandQuietly("QUIT");
        closeConnection();
        if (chatFrame != null) chatFrame.dispose();
    }

    private void closeConnection() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }
}