package lab2.client;

import lab2.protocol.MessageFramer;
import lab2.protocol.Protocol;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Interactive console program for Client and Provider roles.
 * Runs an asynchronous receiver thread to display incoming server messages
 * immediately without interrupting user input.
 */
public class ConsoleApp {
    private final String role;
    private final String host;
    private final int port;
    private volatile boolean running = true;
    private Socket socket;
    private OutputStream outputStream;

    public ConsoleApp(String role, String host, int port) {
        this.role = role.toLowerCase();
        this.host = host;
        this.port = port;
    }

    public void start() {
        String prompt = (Protocol.ROLE_PROVIDER.equals(role) ? "provider" : "client") + "> ";
        System.out.println("==================================================");
        System.out.println("  Coffee Shop " + role.toUpperCase() + " Console");
        System.out.println("  Connecting to server at " + host + ":" + port + "...");
        System.out.println("==================================================");

        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), 5000);
            outputStream = socket.getOutputStream();

            // Send role declaration
            sendRaw(Protocol.CMD_ROLE + " " + role);

            // Background receiver thread to handle server notifications asynchronously
            Thread receiverThread = new Thread(() -> {
                try {
                    MessageFramer framer = new MessageFramer(socket.getInputStream());
                    while (running && !socket.isClosed()) {
                        String msg = framer.nextMessage();
                        if (msg == null) {
                            System.out.println("\n[SERVER DISCONNECT] Server closed the connection. Exiting.");
                            break;
                        }
                        handleIncomingMessage(msg, prompt);
                    }
                } catch (Exception e) {
                    if (running) {
                        System.out.println("\n[CONNECTION LOST] Disconnected from server: " + e.getMessage());
                    }
                } finally {
                    running = false;
                    System.exit(0);
                }
            }, "SocketReceiverThread");
            receiverThread.setDaemon(true);
            receiverThread.start();

            printHelp();

            // Interactive keyboard reading loop
            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
            while (running) {
                System.out.print(prompt);
                String line = reader.readLine();
                if (line == null) {
                    // EOF on standard input
                    break;
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }

                if (line.equalsIgnoreCase("help") || line.equalsIgnoreCase("?")) {
                    printHelp();
                    continue;
                }

                if (line.equalsIgnoreCase("quit") || line.equalsIgnoreCase("exit")) {
                    sendRaw(Protocol.CMD_QUIT);
                    running = false;
                    break;
                }

                sendRaw(line);
                // Allow a brief moment for immediate command replies
                try { Thread.sleep(50); } catch (InterruptedException ignored) {}
            }
        } catch (Exception e) {
            System.err.println("[ERROR] Failed to connect or communicate: " + e.getMessage());
        } finally {
            close();
        }
    }

    private void handleIncomingMessage(String msg, String prompt) {
        if (msg.startsWith(Protocol.RESP_ALERT_LOW_STOCK)) {
            System.out.println("\n🔔 [URGENT RESTOCK ALERT] " + msg);
        } else if (msg.startsWith(Protocol.RESP_ORDER_READY)) {
            System.out.println("\n☕ [ORDER READY NOTIFICATION] " + msg + " - Please collect your order!");
        } else if (msg.startsWith(Protocol.RESP_ORDER_ACCEPTED)) {
            System.out.println("\n✅ [ORDER ACCEPTED] " + msg);
        } else if (msg.startsWith(Protocol.RESP_ORDER_REFUSED)) {
            System.out.println("\n❌ [ORDER REFUSED] " + msg);
        } else if (msg.startsWith(Protocol.RESP_DELIVERY_ACCEPTED)) {
            System.out.println("\n📦 [DELIVERY CONFIRMED] " + msg);
        } else if (msg.startsWith(Protocol.RESP_ERROR)) {
            System.out.println("\n⚠️ [ERROR] " + msg);
        } else {
            System.out.println("\n<<< [SERVER] " + msg);
        }
        System.out.print(prompt);
        System.out.flush();
    }

    private synchronized void sendRaw(String command) {
        if (outputStream == null || socket.isClosed()) return;
        try {
            outputStream.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
        } catch (Exception e) {
            System.err.println("\n[ERROR] Failed to send command: " + e.getMessage());
            running = false;
        }
    }

    private void printHelp() {
        System.out.println("\nAvailable Commands:");
        if (Protocol.ROLE_PROVIDER.equals(role)) {
            System.out.println("  menu                                 - View current stock");
            System.out.println("  delivery <item> <qty> [<item> <qty>] - Bring new products (e.g. delivery coffee 20 croissant 10)");
            System.out.println("  status                               - View server status");
            System.out.println("  help                                 - Show this help message");
            System.out.println("  exit / quit                          - Disconnect and exit");
        } else {
            System.out.println("  menu                                 - View coffee shop menu & stock");
            System.out.println("  order <item> <qty> [<item> <qty>]    - Place order (e.g. order coffee 2 croissant 1)");
            System.out.println("  status                               - Check order queue status");
            System.out.println("  help                                 - Show this help message");
            System.out.println("  exit / quit                          - Disconnect and exit");
        }
        System.out.println();
    }

    private void close() {
        running = false;
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (Exception ignored) {}
    }
}

