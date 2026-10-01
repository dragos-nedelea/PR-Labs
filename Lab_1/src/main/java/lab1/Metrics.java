package lab1;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;

public class Metrics {
    private static final MemoryMXBean MEMORY_BEAN = ManagementFactory.getMemoryMXBean();

    public static class MemorySampler implements AutoCloseable {
        private volatile boolean running = true;
        private long peakHeapBytes = 0;
        private long peakRssKb = 0;
        private final Thread samplerThread;
        private final long pid;

        public MemorySampler() {
            this.pid = ProcessHandle.current().pid();
            // Initial sample
            sample();

            samplerThread = Thread.ofPlatform().name("memory-sampler").daemon(true).start(() -> {
                while (running) {
                    sample();
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            });
        }

        private void sample() {
            long usedHeap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
            if (usedHeap > peakHeapBytes) {
                peakHeapBytes = usedHeap;
            }
        }

        public long getPeakHeapBytes() {
            return peakHeapBytes;
        }

        public double getPeakHeapMb() {
            return peakHeapBytes / (1024.0 * 1024.0);
        }

        public long getProcessRssKb() {
            try {
                Process p = new ProcessBuilder("ps", "-o", "rss=", "-p", String.valueOf(pid)).start();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line = reader.readLine();
                    if (line != null) {
                        return Long.parseLong(line.trim());
                    }
                }
            } catch (Exception ignored) {
            }
            return 0;
        }

        public double getProcessRssMb() {
            long kb = getProcessRssKb();
            return kb / 1024.0;
        }

        @Override
        public void close() {
            running = false;
            samplerThread.interrupt();
            try {
                samplerThread.join(100);
            } catch (InterruptedException ignored) {
            }
            sample();
        }
    }
}
