package lab2.server;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe FIFO order queue supporting order cancellation when clients disconnect.
 */
public class OrderQueue {
    private final LinkedList<Order> queue = new LinkedList<>();
    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition notEmpty = lock.newCondition();
    private volatile boolean stopped = false;

    public void enqueue(Order order) {
        lock.lock();
        try {
            if (stopped) return;
            queue.addLast(order);
            notEmpty.signal();
        } finally {
            lock.unlock();
        }
    }

    public Order take() throws InterruptedException {
        lock.lock();
        try {
            while (queue.isEmpty() && !stopped) {
                notEmpty.await();
            }
            if (stopped && queue.isEmpty()) {
                return null;
            }
            return queue.removeFirst();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Removes and returns all pending orders belonging to the specified client.
     */
    public List<Order> removeOrdersForClient(String clientId) {
        lock.lock();
        try {
            List<Order> removed = new ArrayList<>();
            Iterator<Order> iterator = queue.iterator();
            while (iterator.hasNext()) {
                Order order = iterator.next();
                if (order.getClientId().equals(clientId)) {
                    order.cancel();
                    removed.add(order);
                    iterator.remove();
                }
            }
            return removed;
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return queue.size();
        } finally {
            lock.unlock();
        }
    }

    public void stop() {
        lock.lock();
        try {
            stopped = true;
            notEmpty.signalAll();
        } finally {
            lock.unlock();
        }
    }
}

