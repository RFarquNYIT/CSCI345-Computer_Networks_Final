package messenger;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;

/**
 * Accepts incoming client connections and starts one handler thread per client.
 * Run this class first.
 */
public class MessengerServer {
    public static final int PORT = 6789;

    // Demo credentials only. Replace with a database and hashed passwords.
    // Demo and newly registered accounts are stored in memory.
    static final Map<String, String> ACCOUNTS = new ConcurrentHashMap<>(Map.of(
            "Alpha", "alpha123", "beta", "beta123", "charlie", "charlie123",
            "daniel", "daniel123", "Eren Yeager", "eren123", "frank", "frank123"
    ));
    static final Map<String, String> STATUSES = new ConcurrentHashMap<>();
    static final Map<String, Set<String>> GROUPS = new ConcurrentHashMap<>();

    // Concurrent map allows handler threads to safely find online users.
    static final Map<String, ClientHandler> ONLINE = new ConcurrentHashMap<>();

    public static void main(String[] args) {
        System.out.println("Messenger server starting on port " + PORT);
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket socket = serverSocket.accept();
                System.out.println("Connection from " + socket.getRemoteSocketAddress());
                new Thread(new ClientHandler(socket), "client-handler").start();
            }
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
        }
    }
}
