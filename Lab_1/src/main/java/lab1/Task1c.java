package lab1;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

public class Task1c {
    public static final int BATCH_SIZE = 10_000;
    public static final int QUEUE_CAPACITY = 100;
    private static final String[] POISON_PILL = new String[0];

    public static Result run(File file, int numWorkers) throws Exception {
        BlockingQueue<String[]> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        Result[] workerResults = new Result[numWorkers];
        Thread[] workerThreads = new Thread[numWorkers];

        // Start workers
        for (int i = 0; i < numWorkers; i++) {
            final int workerIdx = i;
            workerResults[workerIdx] = new Result();
            workerThreads[i] = Thread.ofPlatform().name("worker-" + i).start(() -> {
                Result localRes = workerResults[workerIdx];
                try {
                    while (true) {
                        String[] batch = queue.take();
                        if (batch == POISON_PILL) {
                            break;
                        }
                        for (String s : batch) {
                            if (s == null) break;
                            if (!s.isEmpty()) {
                                int val = Integer.parseInt(s.trim());
                                if (val < 0) localRes.negative++;
                                else if (val > 0) localRes.positive++;
                                else localRes.zero++;
                            }
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        // Reader thread (producer)
        Thread readerThread = Thread.ofPlatform().name("reader").start(() -> {
            try (BufferedReader reader = new BufferedReader(new FileReader(file), 1024 * 1024)) {
                String[] currentBatch = new String[BATCH_SIZE];
                int batchIndex = 0;
                String line;

                while ((line = reader.readLine()) != null) {
                    currentBatch[batchIndex++] = line;
                    if (batchIndex == BATCH_SIZE) {
                        queue.put(currentBatch);
                        currentBatch = new String[BATCH_SIZE];
                        batchIndex = 0;
                    }
                }

                // If remaining elements in last batch
                if (batchIndex > 0) {
                    String[] lastBatch = new String[batchIndex];
                    System.arraycopy(currentBatch, 0, lastBatch, 0, batchIndex);
                    queue.put(lastBatch);
                }

                // Put poison pill for each worker
                for (int i = 0; i < numWorkers; i++) {
                    queue.put(POISON_PILL);
                }
            } catch (Exception e) {
                throw new RuntimeException("Reader failed: " + e.getMessage(), e);
            }
        });

        readerThread.join();
        for (Thread wt : workerThreads) {
            wt.join();
        }

        Result total = new Result();
        for (Result r : workerResults) {
            total.add(r);
        }
        return total;
    }
}
