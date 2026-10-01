package lab1;

import java.io.*;
import java.util.concurrent.locks.ReentrantLock;

public class Task1b {

    public static int[] loadAllNumbers(File file, int expectedCount) throws IOException {
        System.out.println("Loading numbers into memory array (unmeasured)...");
        int[] numbers = new int[expectedCount];
        int index = 0;

        try (BufferedReader reader = new BufferedReader(new FileReader(file), 1024 * 1024)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    numbers[index++] = Integer.parseInt(line.trim());
                    if (index >= expectedCount) break;
                }
            }
        }
        System.out.printf("Loaded %,d numbers into array.\n", index);
        return numbers;
    }

    public static class UnsyncedCounters {
        public long negative = 0;
        public long positive = 0;
        public long zero = 0;

        public void count(int val) {
            if (val < 0) negative++;
            else if (val > 0) positive++;
            else zero++;
        }

        public Result toResult() {
            return new Result(negative, positive, zero);
        }
    }

    public static class LockedCounters {
        private long negative = 0;
        private long positive = 0;
        private long zero = 0;
        private final Object lock = new Object();

        public void count(int val) {
            synchronized (lock) {
                if (val < 0) negative++;
                else if (val > 0) positive++;
                else zero++;
            }
        }

        public Result toResult() {
            synchronized (lock) {
                return new Result(negative, positive, zero);
            }
        }
    }

    public static Result runVersion1(int[] numbers, int numThreads) throws Exception {
        UnsyncedCounters counters = new UnsyncedCounters();
        Thread[] threads = new Thread[numThreads];
        int n = numbers.length;

        for (int i = 0; i < numThreads; i++) {
            final int start = (int) ((long) i * n / numThreads);
            final int end = (int) ((long) (i + 1) * n / numThreads);
            threads[i] = Thread.ofPlatform().start(() -> {
                for (int j = start; j < end; j++) {
                    counters.count(numbers[j]);
                }
            });
        }

        for (Thread t : threads) {
            t.join();
        }
        return counters.toResult();
    }

    public static Result runVersion2(int[] numbers, int numThreads) throws Exception {
        LockedCounters counters = new LockedCounters();
        Thread[] threads = new Thread[numThreads];
        int n = numbers.length;

        for (int i = 0; i < numThreads; i++) {
            final int start = (int) ((long) i * n / numThreads);
            final int end = (int) ((long) (i + 1) * n / numThreads);
            threads[i] = Thread.ofPlatform().start(() -> {
                for (int j = start; j < end; j++) {
                    counters.count(numbers[j]);
                }
            });
        }

        for (Thread t : threads) {
            t.join();
        }
        return counters.toResult();
    }

    public static Result runVersion3(int[] numbers, int numThreads) throws Exception {
        Result[] threadResults = new Result[numThreads];
        Thread[] threads = new Thread[numThreads];
        int n = numbers.length;

        for (int i = 0; i < numThreads; i++) {
            final int idx = i;
            final int start = (int) ((long) i * n / numThreads);
            final int end = (int) ((long) (i + 1) * n / numThreads);
            threadResults[idx] = new Result();

            threads[i] = Thread.ofPlatform().start(() -> {
                long neg = 0, pos = 0, zero = 0;
                for (int j = start; j < end; j++) {
                    int val = numbers[j];
                    if (val < 0) neg++;
                    else if (val > 0) pos++;
                    else zero++;
                }
                threadResults[idx].negative = neg;
                threadResults[idx].positive = pos;
                threadResults[idx].zero = zero;
            });
        }

        for (Thread t : threads) {
            t.join();
        }

        Result total = new Result();
        for (Result r : threadResults) {
            total.add(r);
        }
        return total;
    }
}
