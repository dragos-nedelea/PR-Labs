package lab1;

import java.io.File;
import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;

public class Main {
    private static final String DEFAULT_FILE = "numbers.txt";
    private static final String DEFAULT_SPLIT_DIR = "split_files";

    public static void main(String[] args) {
        if (args.length == 0) {
            printHelp();
            return;
        }

        String command = args[0].toLowerCase();
        try {
            switch (command) {
                case "system-info" -> printSystemInfo();
                case "generate-data" -> handleGenerateData(args);
                case "task1a" -> handleTask1a(args);
                case "task1b" -> handleTask1b(args);
                case "task1c" -> handleTask1c(args);
                case "task2" -> handleTask2(args);
                case "help", "--help", "-h" -> printHelp();
                default -> {
                    System.err.println("Unknown command: " + command);
                    printHelp();
                    System.exit(1);
                }
            }
        } catch (Exception e) {
            System.err.println("Error executing command " + command + ": " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void handleGenerateData(String[] args) throws Exception {
        String filePath = DEFAULT_FILE;
        String splitDir = DEFAULT_SPLIT_DIR;

        for (int i = 1; i < args.length; i++) {
            if ("--file".equals(args[i]) && i + 1 < args.length) {
                filePath = args[++i];
            } else if ("--split-dir".equals(args[i]) && i + 1 < args.length) {
                splitDir = args[++i];
            }
        }

        DataGenerator.generate(new File(filePath), new File(splitDir));
    }

    private static void handleTask1a(String[] args) throws Exception {
        int threads = 1;
        String filePath = DEFAULT_FILE;

        for (int i = 1; i < args.length; i++) {
            if ("--threads".equals(args[i]) && i + 1 < args.length) {
                threads = Integer.parseInt(args[++i]);
            } else if ("--file".equals(args[i]) && i + 1 < args.length) {
                filePath = args[++i];
            }
        }

        File file = new File(filePath);
        if (!file.exists()) {
            System.err.printf("Error: File '%s' not found. Run 'generate-data' first.\n", filePath);
            System.exit(1);
        }

        System.out.printf("=== Running Task 1a with %d thread(s) on %s ===\n", threads, filePath);

        long startNs = System.nanoTime();
        Result result;
        double peakHeapMb;
        double peakRssMb;

        try (Metrics.MemorySampler sampler = new Metrics.MemorySampler()) {
            result = Task1a.run(file, threads);
            peakHeapMb = sampler.getPeakHeapMb();
            peakRssMb = sampler.getProcessRssMb();
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

        System.out.println("Result: " + result);
        System.out.printf("Time: %,d ms\n", elapsedMs);
        System.out.printf("Peak Heap Memory: %.2f MB | Peak RSS: %.2f MB\n", peakHeapMb, peakRssMb);
        System.out.printf("METRIC_CSV: Task1a,%d,%d,%.2f,%.2f,%d,%d,%d,%d\n",
                threads, elapsedMs, peakHeapMb, peakRssMb,
                result.negative, result.positive, result.zero, result.total());
    }

    private static void handleTask1b(String[] args) throws Exception {
        int logicalCores = Runtime.getRuntime().availableProcessors();
        int threads = logicalCores;
        String filePath = DEFAULT_FILE;

        for (int i = 1; i < args.length; i++) {
            if ("--threads".equals(args[i]) && i + 1 < args.length) {
                threads = Integer.parseInt(args[++i]);
            } else if ("--file".equals(args[i]) && i + 1 < args.length) {
                filePath = args[++i];
            }
        }

        File file = new File(filePath);
        if (!file.exists()) {
            System.err.printf("Error: File '%s' not found. Run 'generate-data' first.\n", filePath);
            System.exit(1);
        }

        System.out.printf("=== Running Task 1b with %d thread(s) (Logical processors: %d) ===\n", threads, logicalCores);

        // Preload numbers into memory array (unmeasured)
        int[] numbers = Task1b.loadAllNumbers(file, DataGenerator.TOTAL_NUMBERS);

        System.out.println("\n--- Version 1: Shared counters, WITHOUT synchronisation (Run 3 times) ---");
        for (int run = 1; run <= 3; run++) {
            long startNs = System.nanoTime();
            Result res = Task1b.runVersion1(numbers, threads);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
            System.out.printf("Run %d: Time: %,d ms | %s | Correct: %b\n",
                    run, elapsedMs, res, res.isCorrect(DataGenerator.TOTAL_NUMBERS));
            System.out.printf("METRIC_CSV: Task1b_v1_run%d,%d,%d,0,0,%d,%d,%d,%d\n",
                    run, threads, elapsedMs, res.negative, res.positive, res.zero, res.total());
        }

        System.out.println("\n--- Version 2: Shared counters protected by a lock or mutex ---");
        {
            long startNs = System.nanoTime();
            Result res = Task1b.runVersion2(numbers, threads);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
            System.out.printf("Time: %,d ms | %s | Correct: %b\n",
                    elapsedMs, res, res.isCorrect(DataGenerator.TOTAL_NUMBERS));
            System.out.printf("METRIC_CSV: Task1b_v2,%d,%d,0,0,%d,%d,%d,%d\n",
                    threads, elapsedMs, res.negative, res.positive, res.zero, res.total());
        }

        System.out.println("\n--- Version 3: Separate counter for each thread, added together after finish ---");
        {
            long startNs = System.nanoTime();
            Result res = Task1b.runVersion3(numbers, threads);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
            System.out.printf("Time: %,d ms | %s | Correct: %b\n",
                    elapsedMs, res, res.isCorrect(DataGenerator.TOTAL_NUMBERS));
            System.out.printf("METRIC_CSV: Task1b_v3,%d,%d,0,0,%d,%d,%d,%d\n",
                    threads, elapsedMs, res.negative, res.positive, res.zero, res.total());
        }
    }

    private static void handleTask1c(String[] args) throws Exception {
        int workers = 1;
        String filePath = DEFAULT_FILE;

        for (int i = 1; i < args.length; i++) {
            if ("--workers".equals(args[i]) && i + 1 < args.length) {
                workers = Integer.parseInt(args[++i]);
            } else if ("--file".equals(args[i]) && i + 1 < args.length) {
                filePath = args[++i];
            }
        }

        File file = new File(filePath);
        if (!file.exists()) {
            System.err.printf("Error: File '%s' not found. Run 'generate-data' first.\n", filePath);
            System.exit(1);
        }

        System.out.printf("=== Running Task 1c with 1 reader and %d worker(s) on %s ===\n", workers, filePath);

        long startNs = System.nanoTime();
        Result result;
        double peakHeapMb;
        double peakRssMb;

        try (Metrics.MemorySampler sampler = new Metrics.MemorySampler()) {
            result = Task1c.run(file, workers);
            peakHeapMb = sampler.getPeakHeapMb();
            peakRssMb = sampler.getProcessRssMb();
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

        System.out.println("Result: " + result);
        System.out.printf("Time: %,d ms\n", elapsedMs);
        System.out.printf("Peak Heap Memory: %.2f MB | Peak RSS: %.2f MB\n", peakHeapMb, peakRssMb);
        System.out.printf("METRIC_CSV: Task1c,%d,%d,%.2f,%.2f,%d,%d,%d,%d\n",
                workers, elapsedMs, peakHeapMb, peakRssMb,
                result.negative, result.positive, result.zero, result.total());
    }

    private static void handleTask2(String[] args) throws Exception {
        int threads = 1;
        String dirPath = DEFAULT_SPLIT_DIR;

        for (int i = 1; i < args.length; i++) {
            if ("--threads".equals(args[i]) && i + 1 < args.length) {
                threads = Integer.parseInt(args[++i]);
            } else if ("--dir".equals(args[i]) && i + 1 < args.length) {
                dirPath = args[++i];
            }
        }

        File dir = new File(dirPath);
        if (!dir.exists() || !dir.isDirectory()) {
            System.err.printf("Error: Directory '%s' not found.\n", dirPath);
            System.exit(1);
        }

        System.out.printf("=== Running Task 2 with %d thread(s) on directory '%s' ===\n", threads, dirPath);

        long startNs = System.nanoTime();
        Result result;
        double peakHeapMb;
        double peakRssMb;

        try (Metrics.MemorySampler sampler = new Metrics.MemorySampler()) {
            result = Task2.run(dir, threads);
            peakHeapMb = sampler.getPeakHeapMb();
            peakRssMb = sampler.getProcessRssMb();
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

        System.out.println("Result: " + result);
        System.out.printf("Time: %,d ms\n", elapsedMs);
        System.out.printf("Peak Heap Memory: %.2f MB | Peak RSS: %.2f MB\n", peakHeapMb, peakRssMb);
        System.out.printf("METRIC_CSV: Task2,%d,%d,%.2f,%.2f,%d,%d,%d,%d\n",
                threads, elapsedMs, peakHeapMb, peakRssMb,
                result.negative, result.positive, result.zero, result.total());
    }

    private static void printSystemInfo() {
        OperatingSystemMXBean osBean = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        System.out.println("==================================================");
        System.out.println("SYSTEM HARDWARE & RUNTIME PROFILE");
        System.out.println("==================================================");
        System.out.println("Operating System:   " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")");
        System.out.println("Logical Processors: " + Runtime.getRuntime().availableProcessors());
        System.out.printf("Total Physical RAM: %.2f GB\n", osBean.getTotalMemorySize() / (1024.0 * 1024.0 * 1024.0));
        System.out.println("Java Runtime:       " + System.getProperty("java.runtime.name") + " " + System.getProperty("java.version"));
        System.out.println("JVM Vendor:         " + System.getProperty("java.vm.vendor"));
        System.out.println("==================================================");
    }

    private static void printHelp() {
        System.out.println("""
            Laboratory Work 1: Concurrency in Practice
            Usage:
              java -jar lab1.jar system-info
              java -jar lab1.jar generate-data [--file <path>] [--split-dir <dir>]
              java -jar lab1.jar task1a --threads <1|2|4|8|16|32|64> [--file <path>]
              java -jar lab1.jar task1b [--file <path>] [--threads <count>]
              java -jar lab1.jar task1c --workers <1|2|4|8|16|32|64> [--file <path>]
              java -jar lab1.jar task2 --threads <1|2|4> --dir <path>
            """);
    }
}
