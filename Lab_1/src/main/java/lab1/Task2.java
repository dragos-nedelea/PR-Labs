package lab1;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class Task2 {

    public static Result run(File splitDir, int numThreads) throws Exception {
        File[] files = splitDir.listFiles((dir, name) -> name.startsWith("numbers_part_") && name.endsWith(".txt"));
        if (files == null || files.length == 0) {
            // fallback: any 8 .txt files sorted by name
            files = splitDir.listFiles((dir, name) -> name.endsWith(".txt"));
        }
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("No text files found in " + splitDir.getAbsolutePath());
        }

        Arrays.sort(files, Comparator.comparing(File::getName));
        System.out.printf("Found %d files in %s. Running with %d threads...\n", files.length, splitDir.getPath(), numThreads);

        List<List<File>> threadFiles = new ArrayList<>();
        for (int i = 0; i < numThreads; i++) {
            threadFiles.add(new ArrayList<>());
        }
        for (int i = 0; i < files.length; i++) {
            threadFiles.get(i % numThreads).add(files[i]);
        }

        Thread[] threads = new Thread[numThreads];
        Result[] results = new Result[numThreads];

        for (int i = 0; i < numThreads; i++) {
            final int idx = i;
            results[idx] = new Result();
            List<File> assignedFiles = threadFiles.get(i);

            threads[i] = Thread.ofPlatform().name("task2-worker-" + i).start(() -> {
                Result localResult = results[idx];
                for (File f : assignedFiles) {
                    try {
                        // A file is the unit of work: read in a single operation into one byte buffer
                        byte[] data = Files.readAllBytes(f.toPath());
                        parseAndCount(data, localResult);
                    } catch (Exception e) {
                        throw new RuntimeException("Error processing file " + f.getName() + ": " + e.getMessage(), e);
                    }
                }
            });
        }

        for (Thread t : threads) {
            t.join();
        }

        Result total = new Result();
        for (Result r : results) {
            total.add(r);
        }
        return total;
    }

    private static void parseAndCount(byte[] data, Result result) {
        boolean inNumber = false;
        boolean negative = false;
        int currentNumber = 0;

        for (int i = 0; i < data.length; i++) {
            byte b = data[i];
            if (b == '\r') {
                continue;
            }
            if (b == '\n') {
                if (inNumber) {
                    int val = negative ? -currentNumber : currentNumber;
                    if (val < 0) result.negative++;
                    else if (val > 0) result.positive++;
                    else result.zero++;

                    inNumber = false;
                    negative = false;
                    currentNumber = 0;
                }
            } else if (b == '-') {
                inNumber = true;
                negative = true;
                currentNumber = 0;
            } else if (b >= '0' && b <= '9') {
                inNumber = true;
                currentNumber = currentNumber * 10 + (b - '0');
            }
        }
        // Handle possible trailing number without newline
        if (inNumber) {
            int val = negative ? -currentNumber : currentNumber;
            if (val < 0) result.negative++;
            else if (val > 0) result.positive++;
            else result.zero++;
        }
    }
}
