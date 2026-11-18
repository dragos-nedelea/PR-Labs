package lab2.server;

import lab2.protocol.Protocol;

/**
 * Worker thread that prepares orders sequentially from the OrderQueue.
 * Supports interruption and cancellation if a client disconnects during preparation.
 */
public class Worker implements Runnable {
    private final int workerId;
    private final OrderQueue orderQueue;
    private final StockManager stockManager;
    private final CoffeeShopServer server;
    private volatile boolean running = true;
    private volatile Order currentOrder = null;
    private volatile Thread workerThread = null;

    public Worker(int workerId, OrderQueue orderQueue, StockManager stockManager, CoffeeShopServer server) {
        this.workerId = workerId;
        this.orderQueue = orderQueue;
        this.stockManager = stockManager;
        this.server = server;
    }

    public int getWorkerId() {
        return workerId;
    }

    public Order getCurrentOrder() {
        return currentOrder;
    }

    public synchronized void cancelCurrentOrderIfClientMatches(String clientId) {
        Order order = this.currentOrder;
        if (order != null && order.getClientId().equals(clientId)) {
            order.cancel();
            if (workerThread != null) {
                workerThread.interrupt();
            }
        }
    }

    @Override
    public void run() {
        this.workerThread = Thread.currentThread();
        while (running) {
            try {
                Order order = orderQueue.take();
                if (order == null || !running) {
                    break;
                }

                if (order.isCancelled()) {
                    // Order was cancelled while waiting in queue
                    continue;
                }

                this.currentOrder = order;
                order.setStatus(Order.Status.PREPARING);
                server.log("[WORKER " + workerId + "] Started preparing Order #" + order.getId()
                        + " (" + order.getItems() + ", " + order.getTotalPreparationSeconds() + "s) for "
                        + order.getClientEndpoint());

                // Simulate preparation time in 100ms steps to respond rapidly to cancellation
                long totalMillis = (long) order.getTotalPreparationSeconds() * 1000L;
                long elapsed = 0;
                boolean cancelled = false;

                while (elapsed < totalMillis) {
                    if (order.isCancelled() || Thread.currentThread().isInterrupted()) {
                        cancelled = true;
                        break;
                    }
                    long sleepSlice = Math.min(100L, totalMillis - elapsed);
                    Thread.sleep(sleepSlice);
                    elapsed += sleepSlice;
                }

                if (cancelled || order.isCancelled()) {
                    server.log("[WORKER " + workerId + "] Order #" + order.getId() + " cancelled during preparation. Restoring items to stock: " + order.getItems());
                    stockManager.addStock(order.getItems());
                } else {
                    order.setStatus(Order.Status.READY);
                    server.log("[ORDER_READY] Order #" + order.getId() + " is ready for " + order.getClientEndpoint());
                    ClientHandler handler = order.getClientHandler();
                    if (handler != null && handler.isConnected()) {
                        handler.sendMessage(Protocol.RESP_ORDER_READY + " id=" + order.getId());
                    }
                }
            } catch (InterruptedException e) {
                // If interrupted due to order cancellation
                Order order = this.currentOrder;
                if (order != null && order.isCancelled()) {
                    server.log("[WORKER " + workerId + "] Interrupted for cancelled Order #" + order.getId() + ". Restoring items to stock: " + order.getItems());
                    stockManager.addStock(order.getItems());
                }
                if (!running) {
                    break;
                }
            } catch (Exception e) {
                server.log("[ERROR] Worker " + workerId + " error: " + e.getMessage());
            } finally {
                this.currentOrder = null;
            }
        }
    }

    public void stop() {
        this.running = false;
        if (workerThread != null) {
            workerThread.interrupt();
        }
    }
}

