package lab2;

import lab2.client.ConsoleApp;
import lab2.server.CoffeeShopServer;

import java.nio.file.Path;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        if (args.length == 0) {
            printUsageAndExit();
        }

        String role = args[0].toLowerCase();
        String host = "127.0.0.1";
        int port = 8080;
        Integer customWorkers = null;
        Path persistPath = Paths.get("stock_state.properties");

        // Parse command line parameters
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--host", "-h" -> {
                    if (i + 1 < args.length) {
                        host = args[++i];
                    }
                }
                case "--port", "-p" -> {
                    if (i + 1 < args.length) {
                        try {
                            port = Integer.parseInt(args[++i]);
                        } catch (NumberFormatException e) {
                            System.err.println("Invalid port number: " + args[i]);
                            System.exit(1);
                        }
                    }
                }
                case "--workers", "-w" -> {
                    if (i + 1 < args.length) {
                        try {
                            customWorkers = Integer.parseInt(args[++i]);
                        } catch (NumberFormatException e) {
                            System.err.println("Invalid worker count: " + args[i]);
                            System.exit(1);
                        }
                    }
                }
                case "--persist" -> {
                    if (i + 1 < args.length) {
                        persistPath = Paths.get(args[++i]);
                    }
                }
                case "--no-persist" -> persistPath = null;
                default -> {
                    System.err.println("Unknown option: " + args[i]);
                    printUsageAndExit();
                }
            }
        }

        switch (role) {
            case "server" -> {
                try {
                    CoffeeShopServer server = new CoffeeShopServer(host.equals("localhost") ? "0.0.0.0" : host, port, persistPath, customWorkers);
                    // Add shutdown hook
                    Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "ShutdownHookThread"));
                    server.start();
                } catch (Exception e) {
                    System.err.println("Fatal server error: " + e.getMessage());
                    System.exit(1);
                }
            }
            case "client", "provider" -> {
                ConsoleApp app = new ConsoleApp(role, host, port);
                app.start();
            }
            default -> {
                System.err.println("Unknown role: " + role);
                printUsageAndExit();
            }
        }
    }

    private static void printUsageAndExit() {
        System.out.println("Usage:");
        System.out.println("  java -jar lab2.jar server [--host <host>] [--port <port>] [--workers <N>] [--persist <file>]");
        System.out.println("  java -jar lab2.jar client [--host <host>] [--port <port>]");
        System.out.println("  java -jar lab2.jar provider [--host <host>] [--port <port>]");
        System.exit(1);
    }
}

