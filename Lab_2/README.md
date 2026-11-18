# Laboratory Work 2: A Coffee Shop Server

This repository contains the complete Java 21 & Python implementation for **Laboratory Work 2: A Coffee Shop Server** (Network Programming / TCP Sockets / Concurrency).

---

## Table of Contents
- [Project Overview](#project-overview)
- [Architecture & Design](#architecture--design)
- [Directory Structure](#directory-structure)
- [Requirements & Compliance](#requirements--compliance)
- [Quick Start](#quick-start)
- [Interactive Usage Guide](#interactive-usage-guide)
- [Bonus Features](#bonus-features)
- [Verification & Automated Test Suite](#verification--automated-test-suite)

---

## Project Overview

The objective is to implement a multi-threaded, robust TCP server simulating a coffee shop.
- **Direct TCP Socket API**: Built strictly using raw BSD socket equivalents (`ServerSocket`, `Socket` in Java; `socket.socket` in Python). No high-level wrappers (`socketserver`, `TcpListener`, Netty, HTTP, etc.) are used.
- **Three Roles**:
  - `server`: Accepts connections, manages atomic inventory, coordinates FIFO order queue, dispatches orders to worker threads, monitors low-stock conditions, and cancels orders on client disconnects.
  - `client`: Interactive console client that queries the menu, places multi-item orders, receives immediate prep-time acknowledgments, and receives asynchronous `ORDER_READY` notifications.
  - `provider`: Delivers inventory to the shop and receives spontaneous real-time restock alerts whenever any product stock drops below 5.
- **Worker Concurrency**:
  - Exactly one worker per logical CPU core (`Runtime.getRuntime().availableProcessors()`), with customizable worker count support for demonstrations.
  - A thread-safe FIFO queue mediates between client handlers (producers) and workers (consumers).
- **Products & Preparation Times**:
  - `coffee`: 4 seconds
  - `tea`: 3 seconds
  - `croissant`: 2 seconds
- **Fault Tolerance**:
  - Abrupt client disconnections immediately cancel both queued orders and actively prepared orders (interrupting the worker), returning reserved stock to the inventory without losing products.

---

## Architecture & Design

```
+-----------------------------------------------------------------------------------+
|                                Coffee Shop Server                                 |
|                                                                                   |
|   +-------------------+                                                           |
|   |   ServerSocket    |  (Direct raw TCP listening socket on host:port)           |
|   +---------+---------+                                                           |
|             | accept()                                                            |
|             v                                                                     |
|   +---------------------------------------------------------------------------+   |
|   | Connection Threads (ClientHandler)                                        |   |
|   |  - MessageFramer (handles TCP chunking, packet concatenation, max length) |   |
|   |  - Client 1 Handler (reading requests, synchronized outgoing writes)      |   |
|   |  - Client 2 Handler                                                       |   |
|   |  - Provider Handler (registered for low-stock broadcast alerts)           |   |
|   +-------------------------------------+-------------------------------------+   |
|                                         |                                         |
|                 tryDeduct() / addStock()| Enqueue Orders                          |
|                                         v                                         |
|                        +----------------+----------------+                        |
|                        |   StockManager (ReentrantLock)  |                        |
|                        |   - Atomic deduction            |                        |
|                        |   - Persistence (stock_state)   |                        |
|                        +----------------+----------------+                        |
|                                         |                                         |
|                                         v                                         |
|                        +----------------+----------------+                        |
|                        |     FIFO OrderQueue             |                        |
|                        |     (ReentrantLock + Condition) |                        |
|                        +----------------+----------------+                        |
|                                         | take()                                  |
|                    +--------------------+--------------------+                    |
|                    |                    |                    |                    |
|                    v                    v                    v                    |
|             +--------------+     +--------------+     +--------------+            |
|             | Worker 1     |     | Worker 2     |     | Worker N     |            |
|             | (CPU Core 1) |     | (CPU Core 2) |     | (CPU Core N) |            |
|             +-------+------+     +-------+------+     +-------+------+            |
|                     |                    |                    |                   |
|                     +--------------------+--------------------+                   |
|                                          |                                        |
|                                          v (Synchronized write)                   |
|                               Notify: ORDER_READY id=X                            |
+-----------------------------------------------------------------------------------+
```

---

## Directory Structure

```
Labs/Lab_2/
├── pom.xml                               # Maven build descriptor (Java 21, maven-shade)
├── run.sh                                # Helper CLI launcher
├── lab2.jar                              # Shaded executable JAR
├── README.md                             # Architecture, usage, and build documentation
├── REPORT.md                             # Detailed answers to Defense & Control Questions
├── stock_state.properties                # Persisted inventory state across restarts
├── src/main/java/lab2/
│   ├── Main.java                         # CLI argument parser & entrypoint
│   ├── protocol/
│   │   ├── Protocol.java                 # Wire protocol message format & constants
│   │   └── MessageFramer.java            # Byte stream framing & packet boundary handler
│   ├── server/
│   │   ├── CoffeeShopServer.java         # Server socket loop, logging, client registry
│   │   ├── ClientHandler.java            # Client session loop, input validation, framing
│   │   ├── StockManager.java             # Atomic inventory manager & persistence
│   │   ├── OrderQueue.java               # Thread-safe FIFO queue with cancellation
│   │   ├── Worker.java                   # Worker thread, interruptible prep simulation
│   │   ├── Order.java                    # Order model & state
│   │   └── Product.java                  # Product definitions & prep times
│   └── client/
│       └── ConsoleApp.java               # Java interactive console (client & provider)
├── python/
│   └── coffee_app.py                     # Python interactive console (client & provider)
└── scripts/
    └── test_coffee_shop.py               # Comprehensive automated test suite
```

---

## Requirements & Compliance

| Requirement | Implementation Detail | Location |
| :--- | :--- | :--- |
| **Direct Socket API** | Uses `ServerSocket` and `Socket` directly in Java; `socket.socket()` in Python. No `socketserver`, Netty, HTTP, or WebSocket. | [`CoffeeShopServer.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/CoffeeShopServer.java), [`coffee_app.py`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/python/coffee_app.py) |
| **Three Roles** | Server, Client, and Provider supported in single binary/program. | [`Main.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/Main.java), [`ConsoleApp.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/client/ConsoleApp.java) |
| **Command-Line Parameters** | Host, port, workers, persistence file configurable via CLI. | [`Main.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/Main.java) |
| **Preparation Times** | Coffee: 4s, Tea: 3s, Croissant: 2s. Simulated by waiting. | [`Product.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/Product.java), [`Worker.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/Worker.java) |
| **Workers** | Defaults to `Runtime.getRuntime().availableProcessors()` CPU cores. | [`CoffeeShopServer.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/CoffeeShopServer.java) |
| **Detailed Logging** | Every connection, order (accepted, refused, ready), delivery, and error logged with remote endpoint `[IP:port]`. | [`CoffeeShopServer.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/CoffeeShopServer.java), [`ClientHandler.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/ClientHandler.java) |
| **Shared State Protection** | ReentrantLock guards stock deduction/restoration and order queue. | [`StockManager.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/StockManager.java), [`OrderQueue.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/OrderQueue.java) |
| **Disconnection Handling** | Abrupt disconnect cleans queue and interrupts preparing worker, safely restoring stock. | [`CoffeeShopServer.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/CoffeeShopServer.java), [`Worker.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/Worker.java) |

---

## Quick Start

### 1. Build
```bash
./run.sh build
# Or manually with Maven:
mvn clean package -DskipTests
```

### 2. Start the Server
```bash
# Starts server on default port 8080 with 1 worker per CPU core
./run.sh server

# Or with custom port and 2 workers:
./run.sh server --port 8080 --workers 2
```

### 3. Start a Client
In another terminal:
```bash
# Java Client:
./run.sh client --port 8080

# Or Python Client:
./run.sh py-client --port 8080
```

### 4. Start the Provider
In a third terminal:
```bash
# Java Provider:
./run.sh provider --port 8080

# Or Python Provider:
./run.sh py-provider --port 8080
```

---

## Interactive Usage Guide

### Client Commands
| Command | Description | Example |
| :--- | :--- | :--- |
| `menu` | Display current stock of all products | `menu` |
| `order <item> <qty> ...` | Place a multi-item order | `order coffee 2 croissant 1` |
| `status` | View count of orders waiting in shop queue | `status` |
| `help` | Show available commands | `help` |
| `exit` / `quit` | Disconnect and terminate cleanly | `exit` |

### Provider Commands
| Command | Description | Example |
| :--- | :--- | :--- |
| `menu` | Check existing shop inventory | `menu` |
| `delivery <item> <qty> ...` | Restock products into inventory | `delivery coffee 20 croissant 15` |
| `status` | View server status | `status` |
| `help` | Show available commands | `help` |
| `exit` / `quit` | Disconnect cleanly | `exit` |

*When stock drops below 5, the provider automatically receives real-time alerts without prompting:*
```text
🔔 [URGENT RESTOCK ALERT] ALERT LOW_STOCK product=croissant quantity=3
```

---

## Bonus Features

### 1. Cross-Language Interoperability
- A full-featured Python client/provider is provided in [`python/coffee_app.py`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/python/coffee_app.py) using raw BSD sockets (`socket.socket`).
- You can mix and match seamlessly: Java Server + Python Client + Java Provider (or vice-versa).

### 2. Stock Persistence Across Server Restarts
- Whenever stock is deducted or delivered, inventory is persisted to `stock_state.properties` (or custom path passed via `--persist <file>`).
- If the server restarts, it automatically loads the last inventory state rather than re-randomizing.

### 3. LAN Operation Across Multiple Computers
- Server binds by default to `0.0.0.0` (all network interfaces).
- Connect from any computer on the local network using `./run.sh client --host <SERVER_LAN_IP> --port 8080`.

---

## Verification & Automated Test Suite

An automated test suite tests all tasks and bonus criteria end-to-end:
```bash
./run.sh test
```

Test coverage includes:
1. **Task 1**: Menu query, invalid item rejection, negative quantity rejection, valid order acceptance with immediate prep-time response, and asynchronous `ORDER_READY` notification.
2. **Task 2**: Concurrent clients placing orders simultaneously; verified mutual exclusion so stock is never over-allocated or corrupted.
3. **Task 3**: Provider delivery acceptance, client delivery rejection, and spontaneous low-stock alert broadcast when stock falls below 5.
4. **Task 4**: Abrupt client disconnection during preparation; verified immediate worker cancellation and 100% stock restoration. Handling of oversized inputs (>4096 bytes) and malformed commands.
5. **Bonus**: Interoperability with Python client, and persistent stock verification.

