package lab2.server;

import lab2.protocol.Protocol;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class CoffeeShopServer {
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final String host;
    private final int port;
    private final int workerCount;
    private final StockManager stockManager;
    private final OrderQueue orderQueue;
    private final List<Worker> workers = new ArrayList<>();
    private final List<Thread> workerThreads = new ArrayList<>();
    private final Map<String, ClientHandler> activeClients = new ConcurrentHashMap<>();
    private final AtomicLong orderIdSequence = new AtomicLong(1);
    private final Set<Product> alertedLowStock = Collections.synchronizedSet(new HashSet<>());

    private volatile ClientHandler currentProvider = null;
    private volatile boolean running = true;
    private ServerSocket serverSocket;

    public CoffeeShopServer(String host, int port, Path persistPath, Integer customWorkerCount) {
        this.host = (host == null || host.isBlank()) ? "0.0.0.0" : host;
        this.port = port;
        this.workerCount = (customWorkerCount != null && customWorkerCount > 0)
                ? customWorkerCount
                : Runtime.getRuntime().availableProcessors();
        this.stockManager = new StockManager(persistPath);
        this.orderQueue = new OrderQueue();
    }

    public void start() throws IOException {
        // Direct socket API: ServerSocket, bind, listen (backlog), accept
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(host, port), 50);

        log("[SERVER_START] Coffee Shop Server listening on " + host + ":" + port);
        log("[SERVER_START] Logical CPU cores: " + Runtime.getRuntime().availableProcessors() + ". Initializing " + workerCount + " workers.");

        // Initialize and start worker threads
        for (int i = 1; i <= workerCount; i++) {
            Worker worker = new Worker(i, orderQueue, stockManager, this);
            workers.add(worker);
            Thread thread = new Thread(worker, "CoffeeWorker-" + i);
            thread.setDaemon(true);
            workerThreads.add(thread);
            thread.start();
        }

        // Print initial inventory
        Map<Product, Integer> initialStock = stockManager.getSnapshot();
        log("[INITIAL_STOCK] Initial inventory: " + initialStock);

        // Check if any product initially < 5
        checkAndTriggerLowStockAlerts();

        // Main accept loop
        int clientCounter = 0;
        try {
            while (running && !serverSocket.isClosed()) {
                Socket clientSocket = serverSocket.accept();
                clientCounter++;
                String clientId = "client-" + clientCounter;
                ClientHandler handler = new ClientHandler(clientSocket, clientId, this, stockManager, orderQueue);
                activeClients.put(clientId, handler);

                Thread clientThread = new Thread(handler, "ClientHandler-" + clientId);
                clientThread.setDaemon(true);
                clientThread.start();
            }
        } catch (IOException e) {
            if (running) {
                log("[ERROR] Server accept error: " + e.getMessage());
            }
        } finally {
            stop();
        }
    }

    public synchronized void registerProvider(ClientHandler provider) {
        this.currentProvider = provider;
        log("[PROVIDER] Active provider registered: " + provider.getClientEndpoint());
        // Immediately send alerts for any products that are currently below threshold
        sendLowStockAlertsTo(provider);
    }

    public synchronized void checkAndTriggerLowStockAlerts() {
        Map<Product, Integer> lowStock = stockManager.getProductsBelowThreshold(Protocol.LOW_STOCK_THRESHOLD);
        
        // Remove products from alerted set that have been replenished >= threshold
        alertedLowStock.removeIf(p -> !lowStock.containsKey(p));

        if (currentProvider != null && currentProvider.isConnected()) {
            for (Map.Entry<Product, Integer> entry : lowStock.entrySet()) {
                Product p = entry.getKey();
                int qty = entry.getValue();
                if (!alertedLowStock.contains(p)) {
                    currentProvider.sendMessage(Protocol.RESP_ALERT_LOW_STOCK + " product=" + p.getName() + " quantity=" + qty);
                    log("[ALERT] Low stock alert sent to provider " + currentProvider.getClientEndpoint()
                            + " for " + p.getName() + " (quantity: " + qty + ")");
                    alertedLowStock.add(p);
                }
            }
        }
    }

    private synchronized void sendLowStockAlertsTo(ClientHandler provider) {
        Map<Product, Integer> lowStock = stockManager.getProductsBelowThreshold(Protocol.LOW_STOCK_THRESHOLD);
        for (Map.Entry<Product, Integer> entry : lowStock.entrySet()) {
            Product p = entry.getKey();
            int qty = entry.getValue();
            provider.sendMessage(Protocol.RESP_ALERT_LOW_STOCK + " product=" + p.getName() + " quantity=" + qty);
            log("[ALERT] Low stock alert delivered to newly connected provider " + provider.getClientEndpoint()
                    + " for " + p.getName() + " (quantity: " + qty + ")");
            alertedLowStock.add(p);
        }
    }

    public void handleClientDisconnect(ClientHandler client) {
        activeClients.remove(client.getClientId());

        if (client == currentProvider) {
            currentProvider = null;
            log("[PROVIDER_DISCONNECT] Provider at " + client.getClientEndpoint() + " disconnected. Coffee shop continues with existing stock.");
            return;
        }

        // 1. Cancel and restore any orders waiting in the queue
        List<Order> cancelledQueueOrders = orderQueue.removeOrdersForClient(client.getClientId());
        for (Order order : cancelledQueueOrders) {
            stockManager.addStock(order.getItems());
            log("[DISCONNECT] Cancelled queued Order #" + order.getId() + " for disconnected "
                    + client.getClientEndpoint() + ". Items restored to stock: " + order.getItems());
        }

        // 2. Cancel any order currently in preparation by any worker
        for (Worker worker : workers) {
            worker.cancelCurrentOrderIfClientMatches(client.getClientId());
        }
    }

    public long getNextOrderId() {
        return orderIdSequence.getAndIncrement();
    }

    public void log(String message) {
        String timestamp = LocalDateTime.now().format(TIME_FORMATTER);
        System.out.println("[" + timestamp + "] " + message);
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        log("[SERVER_STOP] Shutting down Coffee Shop Server...");

        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {}

        // Stop order queue and workers
        orderQueue.stop();
        for (Worker worker : workers) {
            worker.stop();
        }

        // Close all client sockets
        for (ClientHandler handler : activeClients.values()) {
            handler.close();
        }
        activeClients.clear();

        log("[SERVER_STOP] Server stopped successfully.");
    }

    public StockManager getStockManager() {
        return stockManager;
    }

    public int getWorkerCount() {
        return workerCount;
    }
}

