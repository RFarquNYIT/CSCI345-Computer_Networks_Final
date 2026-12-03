package messenger;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Accepts incoming client connections and starts one handler thread per client.
 * Run this class first.
 */
public class MessengerServer {
    public static final int PORT = 6789;

    // Demo credentials only. Replace with a database and hashed passwords.
    static final Map<String, String> ACCOUNTS = Map.of(
            "alice", "alice123",
            "bob", "bob123",
            "charlie", "charlie123"
    );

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
