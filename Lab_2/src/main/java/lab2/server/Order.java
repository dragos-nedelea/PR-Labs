package lab2.server;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class Order {
    public enum Status {
        PENDING,
        PREPARING,
        READY,
        CANCELLED
    }

    private final long id;
    private final String clientId;
    private final String clientEndpoint;
    private final Map<Product, Integer> items;
    private final int totalPreparationSeconds;
    private final ClientHandler clientHandler;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile Status status = Status.PENDING;

    public Order(long id, String clientId, String clientEndpoint, Map<Product, Integer> items, ClientHandler clientHandler) {
        this.id = id;
        this.clientId = clientId;
        this.clientEndpoint = clientEndpoint;
        this.items = Collections.unmodifiableMap(items);
        this.clientHandler = clientHandler;

        int totalSeconds = 0;
        for (Map.Entry<Product, Integer> entry : items.entrySet()) {
            totalSeconds += entry.getKey().getPreparationTimeSeconds() * entry.getValue();
        }
        this.totalPreparationSeconds = totalSeconds;
    }

    public long getId() {
        return id;
    }

    public String getClientId() {
        return clientId;
    }

    public String getClientEndpoint() {
        return clientEndpoint;
    }

    public Map<Product, Integer> getItems() {
        return items;
    }

    public int getTotalPreparationSeconds() {
        return totalPreparationSeconds;
    }

    public ClientHandler getClientHandler() {
        return clientHandler;
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public boolean cancel() {
        if (cancelled.compareAndSet(false, true)) {
            this.status = Status.CANCELLED;
            return true;
        }
        return false;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "Order #" + id + " " + items + " (" + totalPreparationSeconds + "s, " + status + ")";
    }
}

