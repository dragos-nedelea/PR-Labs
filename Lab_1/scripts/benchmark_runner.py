#!/usr/bin/env python3
import subprocess
import sys
import os
import csv
import re

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
BASE_DIR = os.path.dirname(SCRIPT_DIR)
JAR_PATH = os.path.join(BASE_DIR, "lab1.jar")
NUMBERS_FILE = os.path.join(BASE_DIR, "numbers.txt")
SPLIT_DIR = os.path.join(BASE_DIR, "split_files")
CSV_OUTPUT = os.path.join(BASE_DIR, "benchmark_results.csv")

def run_cmd(cmd):
    print(f"\n>>> Running: {' '.join(cmd)}")
    result = subprocess.run(cmd, cwd=BASE_DIR, capture_output=True, text=True)
    print(result.stdout)
    if result.stderr:
        print(result.stderr, file=sys.stderr)
    if result.returncode != 0:
        raise RuntimeError(f"Command failed with exit code {result.returncode}")
    return result.stdout

def main():
    if not os.path.exists(JAR_PATH):
        print("Building project with Maven...")
        subprocess.run(["mvn", "clean", "package"], cwd=BASE_DIR, check=True)
        # Link jar
        target_jar = os.path.join(BASE_DIR, "target", "concurrency-lab1-1.0.0.jar")
        if os.path.exists(target_jar):
            if os.path.exists(JAR_PATH):
                os.remove(JAR_PATH)
            os.symlink(target_jar, JAR_PATH)

    # 1. Print system info
    run_cmd(["java", "-jar", JAR_PATH, "system-info"])

    # 2. Check or generate data
    if not os.path.exists(NUMBERS_FILE) or not os.path.exists(SPLIT_DIR):
        print("\n=== Generating Dataset (50,000,000 integers) ===")
        run_cmd(["java", "-Xmx4g", "-jar", JAR_PATH, "generate-data", "--file", NUMBERS_FILE, "--split-dir", SPLIT_DIR])

    results = []

    # 3. Benchmark Task 1a (1, 2, 4, 8, 16, 32, 64 threads)
    print("\n================== BENCHMARKING TASK 1a ==================")
    for t in [1, 2, 4, 8, 16, 32, 64]:
        out = run_cmd(["java", "-Xmx4g", "-jar", JAR_PATH, "task1a", "--threads", str(t), "--file", NUMBERS_FILE])
        for line in out.splitlines():
            if line.startswith("METRIC_CSV:"):
                parts = line.split(":", 1)[1].strip().split(",")
                results.append(parts)

    # 4. Benchmark Task 1b (3 versions)
    print("\n================== BENCHMARKING TASK 1b ==================")
    out = run_cmd(["java", "-Xmx4g", "-jar", JAR_PATH, "task1b", "--file", NUMBERS_FILE])
    for line in out.splitlines():
        if line.startswith("METRIC_CSV:"):
            parts = line.split(":", 1)[1].strip().split(",")
            results.append(parts)

    # 5. Benchmark Task 1c (1, 2, 4, 8, 16, 32, 64 workers)
    print("\n================== BENCHMARKING TASK 1c ==================")
    for w in [1, 2, 4, 8, 16, 32, 64]:
        out = run_cmd(["java", "-Xmx4g", "-jar", JAR_PATH, "task1c", "--workers", str(w), "--file", NUMBERS_FILE])
        for line in out.splitlines():
            if line.startswith("METRIC_CSV:"):
                parts = line.split(":", 1)[1].strip().split(",")
                results.append(parts)

    # 6. Benchmark Task 2 (1, 2, 4 threads on local split dir)
    print("\n================== BENCHMARKING TASK 2 (Local) ==================")
    for t in [1, 2, 4]:
        out = run_cmd(["java", "-Xmx4g", "-jar", JAR_PATH, "task2", "--threads", str(t), "--dir", SPLIT_DIR])
        for line in out.splitlines():
            if line.startswith("METRIC_CSV:"):
                parts = line.split(":", 1)[1].strip().split(",")
                results.append(parts)

    # Write to CSV
    header = ["Task", "ThreadsOrWorkers", "TimeMs", "PeakHeapMb", "PeakRssMb", "Negative", "Positive", "Zero", "Total"]
    with open(CSV_OUTPUT, "w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(header)
        writer.writerows(results)

    print(f"\n>>> All benchmarks completed successfully!")
    print(f">>> Results saved to: {CSV_OUTPUT}")

if __name__ == "__main__":
    main()
