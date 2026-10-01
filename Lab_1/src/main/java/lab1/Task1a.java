package lab1;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

public class Task1a {

    public static Result run(File file, int numThreads) throws Exception {
        long fileLength = file.length();
        Thread[] threads = new Thread[numThreads];
        Worker[] workers = new Worker[numThreads];

        for (int i = 0; i < numThreads; i++) {
            long startByte = (long) i * fileLength / numThreads;
            long endByte = (i == numThreads - 1) ? fileLength : (long) (i + 1) * fileLength / numThreads;
            workers[i] = new Worker(file, i, startByte, endByte);
            threads[i] = Thread.ofPlatform().name("task1a-worker-" + i).unstarted(workers[i]);
        }

        // Start all threads
        for (Thread t : threads) {
            t.start();
        }

        // Wait for all threads
        Result grandTotal = new Result();
        for (int i = 0; i < numThreads; i++) {
            threads[i].join();
            grandTotal.add(workers[i].result);
        }

        return grandTotal;
    }

    private static class Worker implements Runnable {
        private final File file;
        private final int threadIndex;
        private final long startByte;
        private final long endByte;
        public final Result result = new Result();

        public Worker(File file, int threadIndex, long startByte, long endByte) {
            this.file = file;
            this.threadIndex = threadIndex;
            this.startByte = startByte;
            this.endByte = endByte;
        }

        @Override
        public void run() {
            try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                long currentFilePos;

                if (threadIndex == 0) {
                    currentFilePos = 0;
                    raf.seek(0);
                } else {
                    // Check byte immediately preceding startByte
                    raf.seek(startByte - 1);
                    int prevByte = raf.read();
                    if (prevByte == '\n') {
                        // startByte is exactly the beginning of a line
                        currentFilePos = startByte;
                    } else {
                        // startByte is inside a line; skip until newline
                        currentFilePos = startByte;
                        while (true) {
                            int b = raf.read();
                            if (b == -1) {
                                return; // EOF reached
                            }
                            currentFilePos++;
                            if (b == '\n') {
                                break;
                            }
                        }
                    }
                }

                // Buffer for reading
                byte[] buffer = new byte[128 * 1024];
                int bufferLength = 0;
                int bufferPos = 0;
                long bufferStartFileOffset = currentFilePos;

                // State machine for integer parsing
                boolean inNumber = false;
                boolean negative = false;
                int currentNumber = 0;
                long lineStartOffset = currentFilePos;

                while (true) {
                    // If buffer is exhausted, read next block
                    if (bufferPos >= bufferLength) {
                        bufferStartFileOffset = currentFilePos;
                        raf.seek(currentFilePos);
                        bufferLength = raf.read(buffer);
                        if (bufferLength <= 0) {
                            // End of file
                            if (inNumber) {
                                int val = negative ? -currentNumber : currentNumber;
                                countVal(val);
                            }
                            break;
                        }
                        bufferPos = 0;
                    }

                    byte b = buffer[bufferPos++];
                    currentFilePos++;

                    if (b == '\r') {
                        continue; // ignore carriage returns
                    }

                    if (b == '\n') {
                        if (inNumber) {
                            int val = negative ? -currentNumber : currentNumber;
                            countVal(val);
                            inNumber = false;
                            negative = false;
                            currentNumber = 0;
                        }
                        // Next line starts at currentFilePos
                        lineStartOffset = currentFilePos;
                        if (lineStartOffset >= endByte) {
                            // All lines starting in [startByte, endByte) have been processed
                            break;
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
            } catch (Exception e) {
                throw new RuntimeException("Worker " + threadIndex + " failed: " + e.getMessage(), e);
            }
        }

        private void countVal(int val) {
            if (val < 0) result.negative++;
            else if (val > 0) result.positive++;
            else result.zero++;
        }
    }
}
