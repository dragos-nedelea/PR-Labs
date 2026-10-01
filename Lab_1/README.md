# Laboratory Work 1: Concurrency in Practice

This repository contains the complete Java 21 implementation and benchmarking suite for **Laboratory Work 1: Concurrency in Practice** (Network Programming / Multithreading).

## Directory Structure
```
.
├── pom.xml                        # Maven project descriptor
├── run.sh                         # Helper CLI launcher
├── lab1.jar                       # Compiled executable jar
├── REPORT.md                      # Comprehensive lab report & control question answers
├── benchmark_results.csv          # Recorded metrics (execution time, peak heap, RSS)
├── numbers.txt                    # 50,000,000 generated integers (369 MB)
├── split_files/                   # 8 split files for Task 2
│   ├── numbers_part_1.txt
│   └── ...
├── charts/                        # Generated vector SVG charts
│   ├── task1a_execution_time.svg
│   ├── task1a_speedup.svg
│   ├── task1a_peak_memory.svg
│   ├── task1b_comparison.svg
│   ├── task1c_execution_time.svg
│   ├── task1c_peak_memory.svg
│   ├── task2_execution_time.svg
│   └── task2_speedup.svg
├── src/main/java/lab1/
│   ├── Main.java                  # CLI dispatcher
│   ├── DataGenerator.java         # High-speed data generator & file splitter
│   ├── Task1a.java                # Multi-threaded file reader with byte partitioning
│   ├── Task1b.java                # 3 counting implementations (unsync, locked, local)
│   ├── Task1c.java                # Producer-Consumer with bounded ArrayBlockingQueue
│   ├── Task2.java                 # Slow storage processor (single byte-buffer reads)
│   ├── Metrics.java               # Peak heap and process RSS memory sampler
│   └── Result.java                # Counter aggregator & checksum validator
└── scripts/
    ├── benchmark_runner.py        # Automated test suite across all configurations
    └── generate_charts.py         # SVG chart generator
```

## Quick Start
```bash
# Build
mvn clean package
ln -sf target/concurrency-lab1-1.0.0.jar lab1.jar

# Run hardware profile
./run.sh system-info

# Run any task
./run.sh task1a --threads 8
./run.sh task1b
./run.sh task1c --workers 8
./run.sh task2 --threads 4 --dir split_files

# Automated benchmark suite and chart generation
python3 scripts/benchmark_runner.py
python3 scripts/generate_charts.py
```

See [REPORT.md](file:///Users/dnedelea/University/Year%203/PR/Labs/Lab_1/REPORT.md) for full analysis, charts, and answers to all defense control questions.
