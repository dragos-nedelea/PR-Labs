package lab2.server;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe stock manager with persistence support.
 * Guarantees atomic verification and deduction so two simultaneous orders
 * cannot over-allocate stock.
 */
public class StockManager {
    private final Map<Product, Integer> inventory = new EnumMap<>(Product.class);
    private final ReentrantLock lock = new ReentrantLock(true); // fair lock
    private final Path persistPath;

    public StockManager(Path persistPath) {
        this.persistPath = persistPath;
        initializeStock();
    }

    private void initializeStock() {
        lock.lock();
        try {
            if (persistPath != null && Files.exists(persistPath)) {
                if (loadFromFile(persistPath)) {
                    return;
                }
            }
            // Generate random stock from 10 to 50 for each product
            for (Product p : Product.values()) {
                int initialAmount = ThreadLocalRandom.current().nextInt(10, 51);
                inventory.put(p, initialAmount);
            }
            saveToFile();
        } finally {
            lock.unlock();
        }
    }

    public Map<Product, Integer> getSnapshot() {
        lock.lock();
        try {
            return new EnumMap<>(inventory);
        } finally {
            lock.unlock();
        }
    }

    public int getQuantity(Product product) {
        lock.lock();
        try {
            return inventory.getOrDefault(product, 0);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Atomically checks if all requested items are in stock, and if so, deducts them at once.
     * If any item is insufficient, leaves stock unchanged and returns false.
     */
    public boolean tryDeduct(Map<Product, Integer> requestedItems, StringBuilder refusalReason) {
        lock.lock();
        try {
            // First check if all items are available
            for (Map.Entry<Product, Integer> entry : requestedItems.entrySet()) {
                Product product = entry.getKey();
                int requestedQty = entry.getValue();
                int available = inventory.getOrDefault(product, 0);
                if (available < requestedQty) {
                    if (refusalReason != null) {
                        refusalReason.append("Insufficient stock for ").append(product.getName())
                                .append(". Requested: ").append(requestedQty)
                                .append(", Available: ").append(available).append(".");
                    }
                    return false;
                }
            }

            // Deduct all items atomically
            for (Map.Entry<Product, Integer> entry : requestedItems.entrySet()) {
                Product product = entry.getKey();
                int requestedQty = entry.getValue();
                inventory.put(product, inventory.get(product) - requestedQty);
            }

            saveToFile();
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Atomically adds stock (from provider delivery or order cancellation).
     */
    public void addStock(Map<Product, Integer> itemsToAdd) {
        lock.lock();
        try {
            for (Map.Entry<Product, Integer> entry : itemsToAdd.entrySet()) {
                Product product = entry.getKey();
                int qty = entry.getValue();
                if (qty > 0) {
                    inventory.put(product, inventory.getOrDefault(product, 0) + qty);
                }
            }
            saveToFile();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns products that currently have less than threshold items in stock.
     */
    public Map<Product, Integer> getProductsBelowThreshold(int threshold) {
        lock.lock();
        try {
            Map<Product, Integer> lowStock = new EnumMap<>(Product.class);
            for (Map.Entry<Product, Integer> entry : inventory.entrySet()) {
                if (entry.getValue() < threshold) {
                    lowStock.put(entry.getKey(), entry.getValue());
                }
            }
            return lowStock;
        } finally {
            lock.unlock();
        }
    }

    private boolean loadFromFile(Path path) {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (Product p : Product.values()) {
                String val = props.getProperty(p.getName());
                if (val == null) return false;
                inventory.put(p, Integer.parseInt(val.trim()));
            }
            return true;
        } catch (Exception e) {
            System.err.println("[WARN] Could not load persisted stock: " + e.getMessage());
            return false;
        }
    }

    private void saveToFile() {
        if (persistPath == null) return;
        Properties props = new Properties();
        for (Map.Entry<Product, Integer> entry : inventory.entrySet()) {
            props.setProperty(entry.getKey().getName(), String.valueOf(entry.getValue()));
        }
        try (OutputStream out = Files.newOutputStream(persistPath)) {
            props.store(out, "Coffee Shop Inventory State");
        } catch (IOException e) {
            System.err.println("[WARN] Could not persist stock: " + e.getMessage());
        }
    }
}

