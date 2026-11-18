package lab2.server;

import lab2.protocol.MessageFramer;
import lab2.protocol.Protocol;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ClientHandler implements Runnable {
    private final Socket socket;
    private final String clientId;
    private final String clientEndpoint;
    private final CoffeeShopServer server;
    private final StockManager stockManager;
    private final OrderQueue orderQueue;

    private volatile boolean connected = true;
    private volatile String role = Protocol.ROLE_CLIENT; // default role

    public ClientHandler(Socket socket, String clientId, CoffeeShopServer server, StockManager stockManager, OrderQueue orderQueue) {
        this.socket = socket;
        this.clientId = clientId;
        this.clientEndpoint = socket.getRemoteSocketAddress() != null 
                ? socket.getRemoteSocketAddress().toString() 
                : "unknown";
        this.server = server;
        this.stockManager = stockManager;
        this.orderQueue = orderQueue;
    }

    public String getClientId() {
        return clientId;
    }

    public String getClientEndpoint() {
        return clientEndpoint;
    }

    public String getRole() {
        return role;
    }

    public boolean isConnected() {
        return connected && !socket.isClosed();
    }

    public synchronized void sendMessage(String message) {
        if (!connected || socket.isClosed()) return;
        try {
            OutputStream out = socket.getOutputStream();
            byte[] bytes = (message + "\n").getBytes(StandardCharsets.UTF_8);
            out.write(bytes);
            out.flush();
        } catch (IOException e) {
            connected = false;
        }
    }

    public void close() {
        connected = false;
        try {
            if (!socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}
    }

    @Override
    public void run() {
        server.log("[CONNECT] Client connected from " + clientEndpoint + " (id=" + clientId + ")");
        try {
            MessageFramer framer = new MessageFramer(socket.getInputStream());
            while (connected && !socket.isClosed()) {
                String line;
                try {
                    line = framer.nextMessage();
                } catch (MessageFramer.MessageTooLongException e) {
                    server.log("[ERROR] From " + clientEndpoint + ": " + e.getMessage());
                    sendMessage(Protocol.RESP_ERROR + " Message exceeds maximum allowed length of " + MessageFramer.MAX_MESSAGE_LENGTH + " bytes");
                    continue;
                }

                if (line == null) {
                    // EOF reached
                    break;
                }

                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }

                handleCommand(line);
            }
        } catch (IOException e) {
            server.log("[INFO] Connection closed with " + clientEndpoint + ": " + e.getMessage());
        } finally {
            close();
            server.handleClientDisconnect(this);
            server.log("[DISCONNECT] Connection finished for " + clientEndpoint);
        }
    }

    private void handleCommand(String line) {
        String[] parts = line.split("\\s+");
        String command = parts[0].toUpperCase(Locale.ROOT);

        switch (command) {
            case Protocol.CMD_ROLE -> handleRole(parts);
            case Protocol.CMD_MENU -> handleMenu();
            case Protocol.CMD_ORDER -> handleOrder(parts);
            case Protocol.CMD_DELIVERY, "DELIVER" -> handleDelivery(parts);
            case Protocol.CMD_STATUS -> handleStatus();
            case Protocol.CMD_QUIT, Protocol.CMD_EXIT -> {
                sendMessage(Protocol.RESP_BYE + " Have a nice day!");
                close();
            }
            default -> {
                server.log("[ERROR] Unknown command from " + clientEndpoint + ": '" + line + "'");
                sendMessage(Protocol.RESP_ERROR + " Unknown command: '" + command + "'. Type HELP for available commands.");
            }
        }
    }

    private void handleRole(String[] parts) {
        if (parts.length < 2) {
            sendMessage(Protocol.RESP_ERROR + " Missing role parameter. Usage: ROLE <client|provider>");
            return;
        }
        String desiredRole = parts[1].toLowerCase(Locale.ROOT);
        if (Protocol.ROLE_CLIENT.equals(desiredRole)) {
            this.role = Protocol.ROLE_CLIENT;
            sendMessage(Protocol.RESP_OK + " Registered as client");
            server.log("[ROLE] Endpoint " + clientEndpoint + " identified as CLIENT");
        } else if (Protocol.ROLE_PROVIDER.equals(desiredRole)) {
            this.role = Protocol.ROLE_PROVIDER;
            server.registerProvider(this);
            sendMessage(Protocol.RESP_OK + " Registered as provider");
            server.log("[ROLE] Endpoint " + clientEndpoint + " identified as PROVIDER");
        } else {
            sendMessage(Protocol.RESP_ERROR + " Unknown role: '" + desiredRole + "'. Allowed: client, provider");
        }
    }

    private void handleMenu() {
        Map<Product, Integer> snapshot = stockManager.getSnapshot();
        StringBuilder sb = new StringBuilder(Protocol.RESP_MENU);
        boolean first = true;
        for (Map.Entry<Product, Integer> entry : snapshot.entrySet()) {
            if (!first) sb.append(", ");
            else sb.append(" ");
            sb.append(entry.getKey().getName()).append(": ").append(entry.getValue());
            first = false;
        }
        sendMessage(sb.toString());
    }

    private void handleOrder(String[] parts) {
        if (Protocol.ROLE_PROVIDER.equals(this.role)) {
            server.log("[ERROR] Provider " + clientEndpoint + " attempted to place an order");
            sendMessage(Protocol.RESP_ERROR + " Providers cannot place orders. Use DELIVERY instead.");
            return;
        }

        if (parts.length < 3 || (parts.length - 1) % 2 != 0) {
            sendMessage(Protocol.RESP_ERROR + " Invalid ORDER format. Usage: ORDER <product> <qty> [<product> <qty> ...]");
            return;
        }

        Map<Product, Integer> orderItems = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i += 2) {
            String prodName = parts[i];
            String qtyStr = parts[i + 1];

            Optional<Product> prodOpt = Product.fromString(prodName);
            if (prodOpt.isEmpty()) {
                server.log("[ERROR] Order from " + clientEndpoint + " refused: Unknown product '" + prodName + "'");
                sendMessage(Protocol.RESP_ERROR + " Unknown product: '" + prodName + "'. Valid products: coffee, tea, croissant");
                return;
            }

            int qty;
            try {
                qty = Integer.parseInt(qtyStr);
                if (qty <= 0) {
                    server.log("[ERROR] Order from " + clientEndpoint + " refused: Non-positive quantity " + qty);
                    sendMessage(Protocol.RESP_ERROR + " Quantity must be a positive integer. Got: " + qtyStr);
                    return;
                }
            } catch (NumberFormatException e) {
                server.log("[ERROR] Order from " + clientEndpoint + " refused: Invalid quantity format '" + qtyStr + "'");
                sendMessage(Protocol.RESP_ERROR + " Quantity must be a valid integer number. Got: '" + qtyStr + "'");
                return;
            }

            Product p = prodOpt.get();
            orderItems.put(p, orderItems.getOrDefault(p, 0) + qty);
        }

        StringBuilder refusalReason = new StringBuilder();
        boolean success = stockManager.tryDeduct(orderItems, refusalReason);

        if (!success) {
            server.log("[ORDER_REFUSED] Endpoint " + clientEndpoint + ": " + refusalReason);
            sendMessage(Protocol.RESP_ORDER_REFUSED + " " + refusalReason);
            return;
        }

        long orderId = server.getNextOrderId();
        Order order = new Order(orderId, clientId, clientEndpoint, orderItems, this);
        server.log("[ORDER_ACCEPTED] Order #" + orderId + " accepted for " + clientEndpoint + ": " + orderItems
                + " (prep time: " + order.getTotalPreparationSeconds() + "s)");

        sendMessage(Protocol.RESP_ORDER_ACCEPTED + " id=" + orderId + " prep_time=" + order.getTotalPreparationSeconds() + "s");

        // Enqueue order for workers
        orderQueue.enqueue(order);

        // Check if any product dropped below threshold
        server.checkAndTriggerLowStockAlerts();
    }

    private void handleDelivery(String[] parts) {
        if (!Protocol.ROLE_PROVIDER.equals(this.role)) {
            server.log("[ERROR] Unauthorized delivery attempt from client " + clientEndpoint);
            sendMessage(Protocol.RESP_ERROR + " A client cannot deliver products. Only the provider is allowed to bring products.");
            return;
        }

        if (parts.length < 3 || (parts.length - 1) % 2 != 0) {
            sendMessage(Protocol.RESP_ERROR + " Invalid DELIVERY format. Usage: DELIVERY <product> <qty> [<product> <qty> ...]");
            return;
        }

        Map<Product, Integer> deliveryItems = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i += 2) {
            String prodName = parts[i];
            String qtyStr = parts[i + 1];

            Optional<Product> prodOpt = Product.fromString(prodName);
            if (prodOpt.isEmpty()) {
                server.log("[ERROR] Delivery from " + clientEndpoint + " failed: Unknown product '" + prodName + "'");
                sendMessage(Protocol.RESP_ERROR + " Unknown product: '" + prodName + "'. Valid products: coffee, tea, croissant");
                return;
            }

            int qty;
            try {
                qty = Integer.parseInt(qtyStr);
                if (qty <= 0) {
                    server.log("[ERROR] Delivery from " + clientEndpoint + " failed: Non-positive quantity " + qty);
                    sendMessage(Protocol.RESP_ERROR + " Quantity must be a positive integer. Got: " + qtyStr);
                    return;
                }
            } catch (NumberFormatException e) {
                server.log("[ERROR] Delivery from " + clientEndpoint + " failed: Invalid quantity format '" + qtyStr + "'");
                sendMessage(Protocol.RESP_ERROR + " Quantity must be a valid integer number. Got: '" + qtyStr + "'");
                return;
            }

            Product p = prodOpt.get();
            deliveryItems.put(p, deliveryItems.getOrDefault(p, 0) + qty);
        }

        stockManager.addStock(deliveryItems);
        server.log("[DELIVERY] Provider " + clientEndpoint + " delivered: " + deliveryItems);

        Map<Product, Integer> snapshot = stockManager.getSnapshot();
        StringBuilder sb = new StringBuilder(Protocol.RESP_DELIVERY_ACCEPTED + " New stock: ");
        boolean first = true;
        for (Map.Entry<Product, Integer> entry : snapshot.entrySet()) {
            if (!first) sb.append(", ");
            sb.append(entry.getKey().getName()).append(": ").append(entry.getValue());
            first = false;
        }
        sendMessage(sb.toString());

        // Re-check low stock alerts (may clear previous alerts or update)
        server.checkAndTriggerLowStockAlerts();
    }

    private void handleStatus() {
        StringBuilder sb = new StringBuilder("STATUS queued_orders_in_shop=").append(orderQueue.size());
        sendMessage(sb.toString());
    }
}

