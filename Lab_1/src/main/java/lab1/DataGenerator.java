package lab1;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public class DataGenerator {
    public static final int TOTAL_NUMBERS = 50_000_000;
    public static final int MIN_VAL = -1_000_000;
    public static final int MAX_VAL = 1_000_000;
    public static final int RANGE = MAX_VAL - MIN_VAL + 1; // 2_000_001
    public static final int NUM_PARTS = 8;
    public static final int NUMBERS_PER_PART = TOTAL_NUMBERS / NUM_PARTS; // 6_250_000

    public static Result generate(File outputFile, File splitDir) throws IOException {
        System.out.printf("Generating %,d random integers into %s...\n", TOTAL_NUMBERS, outputFile.getPath());
        if (outputFile.getParentFile() != null) {
            outputFile.getParentFile().mkdirs();
        }

        Result truth = new Result();
        long startTime = System.currentTimeMillis();

        // Use a 1MB buffer for high-throughput disk writing
        byte[] buffer = new byte[1024 * 1024];
        int bufPos = 0;

        Random rng = new Random(42); // deterministic seed for reproducibility

        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outputFile), 1024 * 1024)) {
            for (int i = 0; i < TOTAL_NUMBERS; i++) {
                int val = MIN_VAL + rng.nextInt(RANGE);
                if (val < 0) truth.negative++;
                else if (val > 0) truth.positive++;
                else truth.zero++;

                // Fast ascii int serialization
                bufPos = writeIntToBuffer(val, buffer, bufPos);
                buffer[bufPos++] = (byte) '\n';

                if (bufPos >= buffer.length - 32) {
                    out.write(buffer, 0, bufPos);
                    bufPos = 0;
                }
            }
            if (bufPos > 0) {
                out.write(buffer, 0, bufPos);
            }
        }

        long elapsed = System.currentTimeMillis() - startTime;
        System.out.printf("Generation complete in %,d ms. File size: %,d bytes\n", elapsed, outputFile.length());
        System.out.println("Ground Truth: " + truth);

        if (splitDir != null) {
            splitFile(outputFile, splitDir);
        }

        return truth;
    }

    public static void splitFile(File inputFile, File splitDir) throws IOException {
        System.out.printf("Splitting %s into %d parts of %,d numbers each in %s...\n",
                inputFile.getName(), NUM_PARTS, NUMBERS_PER_PART, splitDir.getPath());
        splitDir.mkdirs();

        long startTime = System.currentTimeMillis();
        try (BufferedReader reader = new BufferedReader(new FileReader(inputFile), 1024 * 1024)) {
            for (int part = 1; part <= NUM_PARTS; part++) {
                File partFile = new File(splitDir, String.format("numbers_part_%d.txt", part));
                try (BufferedWriter writer = new BufferedWriter(new FileWriter(partFile), 1024 * 1024)) {
                    for (int i = 0; i < NUMBERS_PER_PART; i++) {
                        String line = reader.readLine();
                        if (line == null) {
                            throw new EOFException("Unexpected EOF while splitting part " + part);
                        }
                        writer.write(line);
                        writer.newLine();
                    }
                }
                System.out.printf("  Created %s (%,d bytes)\n", partFile.getName(), partFile.length());
            }
        }
        long elapsed = System.currentTimeMillis() - startTime;
        System.out.printf("Splitting completed in %,d ms.\n", elapsed);
    }

    private static int writeIntToBuffer(int val, byte[] buf, int pos) {
        if (val == 0) {
            buf[pos++] = (byte) '0';
            return pos;
        }
        if (val < 0) {
            buf[pos++] = (byte) '-';
            val = -val;
        }
        // max 7 digits for 1,000,000
        int temp = val;
        int len = 0;
        while (temp > 0) {
            temp /= 10;
            len++;
        }
        int writeIdx = pos + len - 1;
        while (val > 0) {
            buf[writeIdx--] = (byte) ('0' + (val % 10));
            val /= 10;
        }
        return pos + len;
    }
}
