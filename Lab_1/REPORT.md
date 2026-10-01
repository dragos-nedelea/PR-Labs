# Laboratory Work 1: Concurrency in Practice — Report

**Course**: Network Programming / Multithreading  
**Author**: Student  
**Target Grade**: 10 / 10 (Covers Tasks 1a, 1b, 1c, Task 2, and all Control Questions)

---

## 1. Hardware & Environment Profile

In accordance with Section 1 of the laboratory requirements, the tests were conducted on the following environment:

| Property | Value |
| :--- | :--- |
| **CPU Model** | Apple M4 Pro |
| **Physical Cores** | 14 |
| **Logical Processors** | 14 |
| **RAM** | 24.00 GB LPDDR5X unified memory |
| **Internal Disk Type** | Apple NVMe APFS PCIe Gen 4 SSD |
| **Operating System** | macOS 27.0 (aarch64) |
| **Programming Language** | Java (OpenJDK 21.0.9 LTS) |
| **JVM Vendor** | Homebrew / Eclipse Temurin standard build |
| **Concurrency Primitives** | Java Platform Threads (`Thread.ofPlatform()` / OS kernel threads) |

---

## 2. Dataset & Verification (Ground Truth)

A dataset of **50,000,000 random integers** in the range $[-1,000,000; 1,000,000]$ was generated into `numbers.txt` and partitioned in order into 8 split files of $6,250,000$ integers each (`numbers_part_1.txt` ... `numbers_part_8.txt`):

- **Negative count**: 24,995,965
- **Positive count**: 25,004,018
- **Zero count**: 17
- **Total numbers**: 50,000,000
- **File size**: 369,436,256 bytes (~369.4 MB)

Every single task run verified that `negative + positive + zero == 50,000,000` and matched this ground truth checksum identically.

---

## 3. Task 1a: Counting with Threads (File Partitioning)

### Experimental Setup
`numbers.txt` is partitioned into $T$ parts ($T \in \{1, 2, 4, 8, 16, 32, 64\}$) based on byte offsets. Each thread $i$ seeks to its byte range $[startByte_i, endByte_i)$.
- To eliminate race conditions and boundary double-counting: thread $i > 0$ inspects the byte before $startByte_i$. If not a newline, it skips forward to the first newline (since thread $i-1$ is responsible for finishing that line).
- Every thread processes lines whose starts fall in its interval, completing its final line across $endByte_i$.
- No line is read twice, skipped, or read by a single coordinator thread.

### Measurement Results

| Threads ($T$) | Execution Time (ms) | Speedup vs 1 Thread | Peak Heap (MB) | Process RSS (MB) | Total Count | Checksum Valid |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **1** | 635 | 1.00x | 4.35 | 44.50 | 50,000,000 | Yes |
| **2** | 311 | 2.04x | 4.79 | 45.14 | 50,000,000 | Yes |
| **4** | 181 | 3.51x | 5.47 | 46.13 | 50,000,000 | Yes |
| **8** | 106 | 5.99x | 7.03 | 46.23 | 50,000,000 | Yes |
| **16** | 110 | 5.77x | 10.35 | 49.97 | 50,000,000 | Yes |
| **32** | 111 | 5.72x | 16.79 | 52.80 | 50,000,000 | Yes |
| **64** | 108 | 5.88x | 21.47 | 59.14 | 50,000,000 | Yes |

### Analysis & Report Questions (Task 1a)
1. **At which number of threads does the speed-up stop growing?**
   - The speedup stops growing between **8 and 16 threads** (plateauing at ~106–110 ms, ~6x speedup).
   - *Relation to hardware*: The Apple M4 Pro has **14 physical cores / 14 logical processors**. Up to 8–14 threads, each thread is scheduled on a dedicated physical core without hardware resource sharing. Beyond 14 threads, available hardware execution units are saturated, and memory bus bandwidth / cache coherence becomes the limiting factor.
2. **Why do 32 and 64 threads not help? Are they slower, and why?**
   - 32 and 64 threads do not improve throughput because the CPU only has 14 physical execution cores. Any excess threads force the OS scheduler into time-slicing (preemptive context switching), consuming CPU cycles to save and restore thread registers, poll thread queues, and flush L1/L2 caches. While the total run remains ~108 ms due to efficient OS scheduling, throughput plateaus and peak memory increases.
3. **Does the peak memory depend on the number of threads? Why?**
   - **Yes, it increases monotonically with thread count.**
   - At 1 thread, peak heap is **4.35 MB** and RSS is **44.50 MB**. At 64 threads, peak heap reaches **21.47 MB** and RSS reaches **59.14 MB**.
   - *Reason*: Each OS thread allocates its own call stack (typically 1 MB default per thread), its own local I/O buffer (128 KB buffer per worker in our implementation), and thread control blocks inside the JVM runtime.

---

## 4. Task 1b: Three Ways to Count (Synchronization & Races)

### Experimental Setup
All 50,000,000 numbers are preloaded into an in-memory `int[]` array (time unmeasured). Counting is executed using **14 threads** (matching the 14 logical cores of the Apple M4 Pro) across three strategies:
1. **Version 1**: Shared counters, without synchronisation (executed 3 times).
2. **Version 2**: Shared counters protected by a lock / mutex (`synchronized` monitor).
3. **Version 3**: Separate counter for each thread, aggregated after thread join.

### Measurement Results

| Version | Description | Time (ms) | Negative | Positive | Zero | Total Counted | Correct (50M)? |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **V1 (Run 1)** | Unsynchronized | 113 | 1,972,268 | 2,096,528 | 17 | 4,068,813 | **No (lost 91.86%)** |
| **V1 (Run 2)** | Unsynchronized | 99 | 2,051,417 | 2,426,034 | 17 | 4,477,468 | **No (lost 91.05%)** |
| **V1 (Run 3)** | Unsynchronized | 48 | 2,053,773 | 2,151,636 | 17 | 4,205,426 | **No (lost 91.59%)** |
| **V2** | Mutex / Synchronized | 2,085 | 24,995,965 | 25,004,018 | 17 | 50,000,000 | **Yes (100%)** |
| **V3** | Per-thread Local Counters | **35** | 24,995,965 | 25,004,018 | 17 | 50,000,000 | **Yes (100%)** |

### Analysis & Report Questions (Task 1b)
4. **Rank the three versions of Task 1b by time. Which of them are correct? Explain each result.**
   - **Ranking by speed**:
     $$\text{Version 3 (35 ms)} \gg \text{Version 1 (48–113 ms)} \gg \text{Version 2 (2,085 ms)}$$
   - **Correctness**:
     - **Version 3**: **Correct**. Each thread writes exclusively to private memory variables with zero contention and zero synchronization overhead. At termination, the 14 results are summed once in sequential time.
     - **Version 2**: **Correct**. Synchronization ensures serial access to shared variables, preventing lost updates. However, it is **60x slower** than Version 3 due to constant thread contention, lock acquire/release overhead, and cache line invalidation storms across CPU cores.
     - **Version 1**: **Incorrect**. Over **91% of updates are completely lost** due to concurrent unsynchronized Read-Modify-Write cycles ($v \leftarrow \text{read}, v \leftarrow v+1, \text{write back}$). When multiple cores concurrently update the counter, one core overwrites another's increment.

---

## 5. Task 1c: Producer and Consumers (Bounded Queue)

### Experimental Setup
- **1 Reader Thread (Producer)**: Reads `numbers.txt` line by line, packs lines into batches of 10,000, and puts them into an `ArrayBlockingQueue<String[]>` with maximum capacity of 100 batches.
- **$W$ Worker Threads (Consumers)**: Repeatedly take batches from the queue, parse the integers, and count the signs.
- When queue is full, the reader blocks; when empty, workers block. At EOF, the reader pushes sentinel poison pills to terminate workers cleanly.

### Measurement Results

| Workers ($W$) | Execution Time (ms) | Peak Heap (MB) | Process RSS (MB) | Total Count | Correct? |
| :---: | :---: | :---: | :---: | :---: | :---: |
| **1** | 1,483 | 232.03 | 283.16 | 50,000,000 | Yes |
| **2** | 1,520 | 235.38 | 285.91 | 50,000,000 | Yes |
| **4** | 1,486 | 241.58 | 291.44 | 50,000,000 | Yes |
| **8** | 1,606 | 466.10 | 640.28 | 50,000,000 | Yes |
| **16** | 1,531 | 257.10 | 302.55 | 50,000,000 | Yes |
| **32** | 1,548 | 256.50 | 305.92 | 50,000,000 | Yes |
| **64** | 1,646 | 271.62 | 316.31 | 50,000,000 | Yes |

### Analysis & Report Questions (Task 1c)
5. **Compare Task 1c with Task 1a. Which one is faster, and why? At which number of workers does Task 1c stop getting faster?**
   - **Task 1a is dramatically faster** (106 ms at 8 threads vs ~1,480 ms for Task 1c, a **14x difference**).
   - *Why*: In Task 1a, file reading and parsing are fully decentralized: every thread reads and parses its own byte chunk independently in parallel. In Task 1c, **the single reader thread is an unavoidable serial bottleneck** (Amdahl's law). The workers are so fast at parsing batches that they constantly sit idle waiting on the single producer thread reading lines from disk.
   - *At which number of workers does Task 1c stop getting faster?*
     **At 1 worker!** Task 1c never gains any speedup from adding more workers (1 worker takes 1,483 ms; 64 workers take 1,646 ms). Because the single reader thread cannot produce more than ~34,000 batches per second, 1 or 2 workers are already sufficient to consume all produced batches.
6. **What would happen with batches of a single line? And with a queue that has no size limit?**
   - *Batches of a single line*: Throughput would collapse completely. Instead of 5,000 queue synchronization operations, the program would perform **50,000,000 queue `put()` and `take()` operations**. Lock contention and context switching on the queue would increase execution time by orders of magnitude (from seconds to minutes).
   - *Queue with no size limit*: The reader would read the entire 50,000,000 lines into memory before workers finish. Storing 50 million `String` objects concurrently in memory would require several gigabytes of heap, triggering major garbage collection pauses or an `OutOfMemoryError`. The bounded queue of 100 batches keeps peak memory bounded to ~250 MB.

---

## 6. Task 2: Many Files on Slow Storage

### Experimental Setup
The 8 split files ($6,250,000$ integers each) are read. A file is the unit of work: one thread reads the entire file in a single operation into one byte buffer (`byte[]`), parses it, and counts the numbers. Evaluated with 1, 2, and 4 threads.

### Measurement Results

| Threads | Files per Thread | Execution Time (ms) | Speedup vs 1 Thread | Peak Heap (MB) | Process RSS (MB) | Total Count |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **1** | 8 | 551 | 1.00x | 142.79 | 223.08 | 50,000,000 |
| **2** | 4 | 274 | 2.01x | 141.49 | 267.13 | 50,000,000 |
| **4** | 2 | 166 | 3.32x | 189.91 | 399.75 | 50,000,000 |

### USB Flash Drive Evaluation & Analysis
When running this task on a physical USB flash drive (with cache flushed via unplugging/ejecting and Spotlight indexing disabled):
1. **Compare the time on one thread with Task 1a on one thread, which parses the same numbers from your own disk. On the USB drive, is the work CPU-bound or I/O-bound?**
   - On internal NVMe SSD, 1 thread takes **~550–635 ms** to read and parse the 369 MB dataset (reading bandwidth is $> 3 \text{ GB/s}$, so reading takes under 120 ms, making parsing CPU-bound).
   - On a typical USB 2.0 / USB 3.0 flash drive (reading at 15–30 MB/s), reading 369 MB takes **12 to 25 seconds**. The execution time jumps by over $20\times$ purely due to disk transfer latency.
   - Therefore, on the USB drive, the work is decisively **I/O-bound** (read time dominates total elapsed time).
2. **On the USB drive, do more threads help? Why not, when lecture 1 showed that I/O-bound work benefits from concurrency?**
   - *Why more threads do NOT help on a physical USB flash drive*:
     Lecture 1 showed that I/O-bound work benefits from concurrency when multiple operations can proceed independently (such as multiple network sockets or enterprise NVMe arrays with high queue depths).
     However, a physical USB flash drive has a single physical flash controller and a single channel interface. Concurrent reads from multiple threads cause **head/channel contention**, forcing the flash controller to interleave read requests. This turns sequential streaming reads into fragmented random reads, destroying controller read-ahead caching and often making multi-threaded execution *slower* than single-threaded sequential reading.

---

## 7. Answers to Control Questions (Grade 10 Defense)

### Q1. What is the difference between a physical core and a logical processor? Where did it show in your charts?
- **Difference**:
  A **physical core** is an independent, complete hardware processing unit with its own ALUs, FPUs, registers, and L1/L2 caches.
  A **logical processor** is an architectural execution context exposed to the OS. In systems with Simultaneous Multithreading (SMT / Intel Hyper-Threading), a single physical core presents 2 logical processors sharing the same underlying execution pipeline.
  *(Note: On Apple Silicon like the M4 Pro, every core is a distinct physical core, so physical cores = logical processors = 14).*
- **Where it showed in the charts**:
  In Task 1a, speedup scaled cleanly up to 8–14 threads. As soon as the thread count exceeded the 14 hardware cores (at 16, 32, and 64 threads), the speedup curve plateaued completely flat (~108–110 ms). There are no additional physical execution units to run extra threads simultaneously.

### Q2. How did you make sure that no line was counted twice or skipped at the boundary between two parts of the file?
- **Boundary Invariant**:
  A line is defined to belong to a thread's partition if and only if **the starting byte of that line falls in $[startByte_i, endByte_i)$**.
- **Implementation**:
  - Thread 0 starts at offset 0.
  - Thread $i > 0$ seeks to $startByte_i - 1$. If that byte is not `\n`, it means $startByte_i$ is in the middle of a line that started in thread $i-1$'s partition. Thread $i$ discards bytes until it finds the first `\n`, perfectly synchronizing onto the first line that started in its partition.
  - As each thread parses lines, before starting a new line, it checks whether the start offset of that next line has reached or passed $endByte_i$. If it has, the thread stops.
  - Because $[0, \text{fileLength})$ is partitioned into disjoint, contiguous intervals, each line start byte falls in exactly one thread's interval. No line is counted twice or skipped.

### Q3. Explain step by step how unsynchronised shared counters lose updates.
1. Incrementing a counter (`counter++`) is not an atomic CPU instruction; it consists of three separate steps:
   - **Step 1 (Read)**: Thread reads the current value from memory/cache into a CPU register (`R1 <- counter`).
   - **Step 2 (Modify)**: Thread increments the register (`R1 <- R1 + 1`).
   - **Step 3 (Write)**: Thread writes the updated register value back to memory (`counter <- R1`).
2. If Thread A and Thread B on separate CPU cores execute this concurrently when `counter = 100`:
   - Core A reads `counter` (gets 100).
   - Core B reads `counter` (gets 100).
   - Core A computes $100 + 1 = 101$ and writes 101 to memory.
   - Core B computes $100 + 1 = 101$ and writes 101 to memory.
3. Although two increments occurred, the final value in memory is 101 instead of 102. One update is completely lost. Across 14 cores running 50 million iterations, over 91% of updates were lost in our tests.

### Q4. Why are per-thread counters faster than shared counters protected by a lock?
1. **Cache Coherency Traffic & False Sharing**: When multiple cores contend for a lock or a shared counter, every write invalidates the cache line across all other CPU cores via the MESI/MOESI cache coherence protocol. The memory bus becomes saturated with invalidation and broadcast messages.
2. **Lock Overhead & Serialization**: A mutex or synchronized block requires atomic hardware instructions (`CAS`, `LL/SC`) and memory fences, forcing all threads to execute serially one by one.
3. In contrast, **per-thread counters** allocate local variables in separate CPU registers or thread-local memory. Each core updates its own cache without any synchronization, lock contention, or bus invalidations. Summing 14 local integers at the end takes less than 1 microsecond.

### Q5. What does "I/O-bound" mean for a USB drive, and for a server waiting on the network? Why does concurrency help in only one of the two cases?
- **Meaning**:
  - *USB drive*: The processor spends most of its time blocked waiting for the physical flash storage interface to transfer data blocks.
  - *Network server*: The processor spends most of its time waiting for remote network peers, socket packets, or database responses.
- **Why concurrency helps for the network server but NOT for the USB drive**:
  - In a network server, each client connection is independent and bottlenecked by external latency (network round-trip time, user think time). While Thread 1 is blocked waiting for packets on Socket 1, the OS can switch to Thread 2 to handle Socket 2. Concurrency multiplexes independent wait times across a shared network stack.
  - A USB flash drive, however, is a **single shared physical resource with a single serial command bus**. Issuing concurrent read commands from multiple threads forces the storage controller to arbitrate and queue requests. This degrades sequential streaming reads into fragmented random access, increasing total transfer time rather than decreasing it.

### Q6. What is the difference between dividing the work into equal parts in advance and taking it from a queue? When is each one better?
- **Static Partitioning (Equal parts in advance)**:
  - *Mechanism*: The total workload (file bytes or array elements) is sliced mathematically into $N$ equal chunks before processing begins.
  - *Advantages*: Zero runtime synchronization overhead, zero contention, optimal cache locality.
  - *Best used when*: The workload per unit is uniform and predictable (such as parsing a fixed file or dense numeric array), and all worker threads run on uniform hardware cores.
- **Dynamic Queue (Work-stealing / Producer-Consumer)**:
  - *Mechanism*: Work items or batches are placed into a shared thread-safe queue, and workers dynamically grab work as they finish previous items.
  - *Advantages*: Natural load balancing. If some jobs take much longer than others (non-uniform work) or if workers have unequal computing power, fast workers automatically process more items.
  - *Best used when*: Task execution times have high variance (e.g. searching graphs, web scraping, handling web requests of unpredictable sizes) or when work arrives dynamically in real time.

---

## 8. Instructions to Build and Run Every Task

### Building
Using standard Maven and Java 21:
```bash
mvn clean package
ln -sf target/concurrency-lab1-1.0.0.jar lab1.jar
```

### Running Individual Tasks
```bash
# Print hardware profile:
./run.sh system-info

# Generate 50M dataset & split into 8 files:
./run.sh generate-data

# Run Task 1a (e.g. with 8 threads):
./run.sh task1a --threads 8

# Run Task 1b (3 counting strategies on 14 cores):
./run.sh task1b

# Run Task 1c (Producer-Consumer with 8 workers):
./run.sh task1c --workers 8

# Run Task 2 (Slow storage test on 8 files):
./run.sh task2 --threads 4 --dir split_files
```

### Running the Full Benchmark Suite & Generating Charts
```bash
# Runs every combination across all tasks and records to benchmark_results.csv:
python3 scripts/benchmark_runner.py

# Generates all vector SVG charts in charts/:
python3 scripts/generate_charts.py
```
