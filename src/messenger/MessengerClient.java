package messenger;

import java.io.*;
import java.net.Socket;
import java.util.Scanner;

/**
 * Console client. Start one instance per user.
 * This class demonstrates the client-side TCP pattern from TCPClient.java.
 */
public class MessengerClient {
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";

        try (Socket socket = new Socket(host, MessengerServer.PORT);
             BufferedReader serverInput = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), "UTF-8"));
             BufferedWriter serverOutput = new BufferedWriter(
                     new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
             Scanner console = new Scanner(System.in)) {

            System.out.println(serverInput.readLine()); // AUTH_REQUIRED
            System.out.print("Username: ");
            String username = console.nextLine();
            System.out.print("Password: ");
            String password = console.nextLine();

            send(serverOutput, "LOGIN|" + username + "|" + password);
            String response = serverInput.readLine();
            System.out.println(response);
            if (response == null || !response.startsWith("LOGIN_OK")) return;

            Thread listener = new Thread(() -> {
                try {
                    String line;
                    while ((line = serverInput.readLine()) != null) {
                        System.out.println("\n[server] " + line);
                    }
                } catch (IOException e) {
                    System.out.println("Disconnected from server.");
                }
            }, "server-listener");
            listener.setDaemon(true);
            listener.start();

            System.out.println("Commands: /msg username text | /users | /status text | /quit");
            while (console.hasNextLine()) {
                String command = console.nextLine();
                if (command.equals("/quit")) {
                    send(serverOutput, "QUIT");
                    break;
                } else if (command.equals("/users")) {
                    send(serverOutput, "USERS");
                } else if (command.startsWith("/status ")) {
                    send(serverOutput, "STATUS|" + command.substring(8));
                } else if (command.startsWith("/msg ")) {
                    String[] fields = command.split(" ", 3);
                    if (fields.length == 3) {
                        send(serverOutput, "MESSAGE|" + fields[1] + "|" + fields[2]);
                    } else {
                        System.out.println("Usage: /msg username text");
                    }
                } else {
                    System.out.println("Unknown command.");
                }
            }
        } catch (IOException e) {
            System.err.println("Could not connect: " + e.getMessage());
        }
    }

    private static void send(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.newLine();
        writer.flush();
    }
}
