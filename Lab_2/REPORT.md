# Laboratory Work 2: Defense Report & Control Questions

**Course**: Network Programming / Concurrent Programming  
**Topic**: A Coffee Shop Server (TCP Sockets, Multi-threading, Synchronization, Protocol Design)  
**Language**: Java 21 & Python 3  

---

## Table of Contents
1. [Task 1 Defense Questions](#1-task-1-defense-questions)
2. [Task 2 Defense Questions](#2-task-2-defense-questions)
3. [Task 3 Defense Questions](#3-task-3-defense-questions)
4. [Task 4 Defense Questions](#4-task-4-defense-questions)
5. [Control Questions (1 to 7)](#5-control-questions)

---

## 1. Task 1 Defense Questions

### Question 1.1: How does your code cut the received bytes into messages? What does it do when a message arrives in two pieces, or two messages arrive in one receive?

**Answer:**  
TCP is a byte-stream protocol, not a message-based protocol. It offers no intrinsic concept of message boundaries—data sent over TCP may be fragmented across multiple IP packets or coalesced into a single packet depending on MTU, Nagle's algorithm, and operating system socket buffers.

In our implementation, message boundaries are handled by [`MessageFramer`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/protocol/MessageFramer.java):

```java
public class MessageFramer {
    private final InputStream inputStream;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final byte[] readBuffer = new byte[1024];

    public synchronized String nextMessage() throws IOException, MessageTooLongException {
        while (true) {
            byte[] currentBytes = buffer.toByteArray();
            int newlineIndex = findNewline(currentBytes);

            if (newlineIndex != -1) {
                String message = new String(currentBytes, 0, newlineIndex, StandardCharsets.UTF_8);
                if (message.endsWith("\r")) {
                    message = message.substring(0, message.length() - 1);
                }
                buffer.reset();
                int remainingLength = currentBytes.length - (newlineIndex + 1);
                if (remainingLength > 0) {
                    buffer.write(currentBytes, newlineIndex + 1, remainingLength);
                }
                return message;
            }

            int bytesRead = inputStream.read(readBuffer);
            if (bytesRead == -1) {
                // EOF
                return null;
            }
            buffer.write(readBuffer, 0, bytesRead);
        }
    }
}
```

#### How it handles the two edge cases:
1. **Message arrives in two pieces (Fragmented)**:
   - Suppose the client sends `ORDER coffee 2\n`. The first `read()` receives `ORDER co`.
   - `MessageFramer` appends `ORDER co` into `buffer`. It scans for `\n`, finds none, and calls `inputStream.read(readBuffer)` again.
   - The second `read()` receives `ffee 2\n`. This is appended to `buffer`.
   - The scanner finds `\n` at index 14, slices `ORDER coffee 2`, extracts it, and returns the complete message to the caller.
2. **Two messages arrive in one receive (Concatenated / Merged)**:
   - Suppose the client rapidly sends `MENU\nORDER tea 1\n`. The OS receives both in a single 17-byte buffer.
   - The first call to `nextMessage()` locates the first `\n` after `MENU`. It returns `"MENU"` and retains the remaining bytes (`ORDER tea 1\n`) in `buffer`.
   - The very next call to `nextMessage()` immediately finds `\n` in the retained buffer without performing an additional socket read, returning `"ORDER tea 1"`.

---

### Question 1.2: Why does the server answer at once, and tell the client later that the order is ready? What would the client see otherwise?

**Answer:**  
The server acknowledges the order immediately (`ORDER_ACCEPTED id=X prep_time=Ys`) and informs the client later via `ORDER_READY id=X` for two critical reasons:

1. **Responsiveness and User Experience**:
   - Preparing an order takes real time (e.g., 2 coffees + 1 tea + 1 croissant = $4 \times 2 + 3 + 2 = 13\text{ seconds}$).
   - If the server blocked the socket until the order finished, the client application would freeze during those 13 seconds. The user would not know if their request was received, if their connection timed out, or if the server crashed.
   - By answering immediately, the client receives instant confirmation: order ID, reservation of stock, and an exact preparation estimate.
2. **Full-Duplex Interactivity**:
   - While the order is being prepared in the background by a worker thread, the client's connection remains free. The client can continue issuing queries (e.g. asking for `MENU`, checking `STATUS`, or placing additional orders).
   - If the server did not answer right away, the client would see an unresponsive, blocking interface.

---

## 2. Task 2 Defense Questions

### Question 2.1: Which data is shared between threads in your server, and how is each of them protected?

**Answer:**  
In our multi-threaded server architecture, the following data structures are shared across threads:

| Shared Resource | Accessing Threads | Protection Mechanism |
| :--- | :--- | :--- |
| **Inventory Stock Map** (`Map<Product, Integer>`) | Multiple `ClientHandler` threads (deducting stock) and `Worker` threads (restoring stock upon cancellation) | Guarded by a fair `ReentrantLock` inside [`StockManager`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/StockManager.java). `tryDeduct()` and `addStock()` execute entirely within lock boundaries. |
| **Order Queue** (`LinkedList<Order>`) | `ClientHandler` threads (enqueuing orders and removing orders on client disconnect) and `Worker` threads (dequeuing orders via `take()`) | Guarded by a dedicated `ReentrantLock` and `Condition` variable (`notEmpty`) in [`OrderQueue`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/OrderQueue.java). |
| **Client Socket Output Stream** | The connection's `ClientHandler` thread (sending responses) and any `Worker` thread (sending `ORDER_READY`) | Guarded by `synchronized (this)` on [`ClientHandler.sendMessage()`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/ClientHandler.java). |
| **Active Clients & Provider Registry** | Acceptor thread, `ClientHandler` threads, and `CoffeeShopServer` | Stored in `ConcurrentHashMap<String, ClientHandler>` and `volatile ClientHandler currentProvider`. |
| **Order ID Sequence** | All `ClientHandler` threads | `AtomicLong orderIdSequence` utilizing atomic CPU compare-and-swap (CAS) instructions. |

---

### Question 2.2: Two clients order the last croissant at the same moment. Show, step by step, what could go wrong without your protection.

**Answer:**  
Suppose only 1 croissant remains in stock (`stock = 1`). Client A and Client B both send `ORDER croissant 1` at the exact same moment on two separate threads ($T_A$ and $T_B$).

#### Execution Without Synchronization (Race Condition):
1. **$T_A$ reads stock**: Reads `stock = 1`. Checks condition: `1 >= 1` (true).
2. **Context switch**: OS pre-empts $T_A$ before it decrements the variable.
3. **$T_B$ reads stock**: Reads `stock = 1`. Checks condition: `1 >= 1` (true).
4. **$T_B$ updates stock**: Decrements `stock = 1 - 1 = 0`. Sends `ORDER_ACCEPTED` to Client B.
5. **$T_A$ resumes execution**: Decrements `stock = 0 - 1 = -1`. Sends `ORDER_ACCEPTED` to Client A.

#### Consequence:
Both clients were promised the last croissant! The inventory becomes negative ($-1$), creating a phantom croissant that does not physically exist.

#### How our code prevents this:
In [`StockManager.tryDeduct()`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/StockManager.java), stock inspection and deduction occur inside an atomic critical section:
```java
lock.lock();
try {
    if (inventory.get(croissant) < requested) {
        return false; // refused
    }
    inventory.put(croissant, inventory.get(croissant) - requested);
    return true; // accepted
} finally {
    lock.unlock();
}
```
Only one thread acquires the lock. Client A reserves the croissant and reduces stock to 0. When Client B acquires the lock, it sees stock is 0, is refused immediately, and receives `"ORDER_REFUSED Insufficient stock for croissant. Requested: 1, Available: 0"`.

---

### Question 2.3: A worker tells a client that its order is ready while the thread of that client is reading from the same connection. What must you take care of?

**Answer:**  
In TCP sockets, bidirectional communication is full-duplex: reading from the socket's `InputStream` and writing to its `OutputStream` can occur concurrently without conflict in the TCP stack.

However, two critical issues must be resolved:
1. **Multiple Concurrent Writers to the Output Stream**:
   - The `ClientHandler` thread writes responses (such as answers to `MENU` or `STATUS`).
   - A `Worker` thread writes the asynchronous notification `ORDER_READY id=X`.
   - If both write to the `OutputStream` at the same time without synchronization, byte chunks could interleave:
     `MEORDER_READY id=1\nNU coffee: 10\n`
     This corrupts the wire protocol.
   - **Solution**: In [`ClientHandler.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/ClientHandler.java), `sendMessage(String message)` is `synchronized`. Both the worker thread and the handler thread must acquire the monitor lock of the `ClientHandler` before writing to the output stream, ensuring message atomicity.
2. **Client Disconnection While Worker is Writing**:
   - If the client closed the socket, the worker's write would throw an `IOException` ("Broken pipe" or "Socket closed").
   - **Solution**: The synchronized write checks `!socket.isClosed()` and catches `IOException` gracefully without crashing the worker thread.

---

### Question 2.4: Why one worker per CPU core? The workers spend their time waiting: what would happen with twice as many?

**Answer:**  
1. **Why 1 worker per CPU core**:
   - In traditional compute-bound workloads, optimal throughput is achieved when the number of active worker threads equals the number of physical/logical CPU cores ($N_{\text{threads}} = N_{\text{cores}}$). This avoids thread context-switching overhead while saturating hardware capacity.
   - In this lab, preparation time simulates actual kitchen/machine capacity (e.g. coffee machines and ovens). The CPU core count was chosen as a concrete proxy for hardware physical capacity.
2. **What would happen with twice as many workers**:
   - If workers are simulating preparation by sleeping (`Thread.sleep()`), they are **I/O-bound / idle threads**.
   - With twice as many workers, the shop would effectively double its kitchen concurrency: twice as many orders would be prepared simultaneously in wall-clock time.
   - However, each thread consumes operating system resources: a thread stack (typically 1 MB default in the 64-bit JVM) and OS kernel thread control block structures.
   - If scaled excessively (e.g., thousands of threads), the OS would incur significant memory overhead and thread scheduling penalties.

---

## 3. Task 3 Defense Questions

### Question 3.1: How does your server know which connection is the provider?

**Answer:**  
Connections identify their role upon connecting via the protocol handshake:
- When a client connects, it sends `ROLE client`.
- When the provider connects, it sends `ROLE provider`.

In [`ClientHandler.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/ClientHandler.java):
```java
if ("provider".equals(desiredRole)) {
    this.role = Protocol.ROLE_PROVIDER;
    server.registerProvider(this);
}
```
When `server.registerProvider(this)` is called, the server:
1. Stores the reference to the provider's `ClientHandler` in `currentProvider`.
2. Checks whether any products currently have low stock ($< 5$), and immediately sends alerts for those products to the newly connected provider.
3. Restricts incoming commands: only connections where `role.equals("provider")` are permitted to execute `DELIVERY`. Any attempt by a client to execute `DELIVERY` is rejected with:
   `ERROR A client cannot deliver products. Only the provider is allowed to bring products.`

---

### Question 3.2: A delivery and an order change the stock at the same moment. Show that no change is lost.

**Answer:**  
Consider a scenario where stock of `coffee = 10`.
- Client places an order for 4 coffees (decrements by 4).
- Provider delivers 20 coffees (increments by 20).

In [`StockManager.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/StockManager.java), both `tryDeduct()` and `addStock()` acquire the exact same `ReentrantLock`:

```
Client Thread                             Provider Thread
-------------                             ---------------
tryDeduct(coffee: 4)                      addStock(coffee: 20)
lock.lock() [ACQUIRED]                    lock.lock() [BLOCKED, WAITS]
reads stock = 10
stock = 10 - 4 = 6
persists stock (6)
lock.unlock() [RELEASED] ----------------> lock.lock() [ACQUIRED]
                                          reads stock = 6
                                          stock = 6 + 20 = 26
                                          persists stock (26)
                                          lock.unlock() [RELEASED]
```

Because both operations are serialized by the mutual-exclusion lock, neither thread can read stale inventory or overwrite the other's update. Final stock is guaranteed to be $10 - 4 + 20 = 26$. No update is lost.

---

### Question 3.3: Which thread sends the alert to the provider, and when?

**Answer:**  
In our design, alerts are triggered in two situations:

1. **When an order drops stock below 5**:
   - The thread executing this is the **`ClientHandler` thread** of the client that just ordered.
   - In `ClientHandler.handleOrder()`, immediately after `stockManager.tryDeduct()` succeeds, it calls `server.checkAndTriggerLowStockAlerts()`.
   - The server inspects if any product is below 5 and has not yet been alerted. If true and a provider is connected, it calls `currentProvider.sendMessage(...)`.
2. **When the provider connects to a shop that already has low stock**:
   - The thread executing this is the **`ClientHandler` thread of the provider itself**.
   - Upon receiving `ROLE provider`, `server.registerProvider()` is called, which scans current inventory and immediately transmits alerts for all items with stock $< 5$.

---

## 4. Task 4 Defense Questions

### Question 4.1: How does your server notice that a client has disappeared? Which kind of disappearance does it notice at once, and which one not?

**Answer:**  

1. **How the server notices**:
   - Each client connection has a dedicated handler thread blocked on `InputStream.read()` inside `MessageFramer`.
   - **Clean close or killed process**: When the client closes its connection or the process is killed (`kill -9`, Task Manager, or client exit), the operating system kernel closes the socket and sends a TCP `FIN` (or `RST`) packet.
   - On the server, `read()` immediately unblocks and returns `-1` (EOF) or throws a `SocketException` ("Connection reset"). The server's read loop terminates and enters the `finally` block, triggering `handleClientDisconnect()`. This is noticed **at once**.
2. **Which disappearance is NOT noticed at once**:
   - **Abrupt network loss / pulled cable / ungraceful power cut**:
   - No TCP `FIN` or `RST` can be sent over the severed wire. The TCP connection enters a "half-open" state.
   - The server has no way of knowing the network dropped until it attempts to send data to the dead peer (which eventually fails after TCP retransmission timeouts expire), or until TCP Keep-Alive probes timeout (which takes minutes to hours by default).

---

### Question 4.2: A client disappears while a worker is preparing its order. How does the worker find out and stop, and how do the products get back to the stock?

**Answer:**  

1. **How the worker finds out and stops**:
   - When the client disconnects, `handleClientDisconnect(clientHandler)` is invoked on the server.
   - The server calls `worker.cancelCurrentOrderIfClientMatches(clientId)` on all workers.
   - The worker marks `order.cancel()`, setting `cancelled = true`.
   - The worker thread is explicitly interrupted via `workerThread.interrupt()`.
   - Inside [`Worker.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/Worker.java), the preparation simulation loop sleeps in short 100ms slices:
     ```java
     while (elapsed < totalMillis) {
         if (order.isCancelled() || Thread.currentThread().isInterrupted()) {
             cancelled = true;
             break;
         }
         Thread.sleep(sleepSlice);
         elapsed += sleepSlice;
     }
     ```
   - When interrupted, `Thread.sleep()` immediately throws `InterruptedException` or the loop detects `order.isCancelled() == true`. The preparation loop aborts immediately without waiting for the remaining duration.
2. **How products get back to stock**:
   - The worker catches the interruption / cancellation, logs the cancellation, and calls:
     ```java
     stockManager.addStock(order.getItems());
     ```
   - All items that were reserved for this order are atomically restored to the inventory under `stockManager`'s lock.
   - The worker discards the partial preparation, resets `currentOrder = null`, and proceeds to take the next waiting order from the queue.

---

### Question 4.3: Why must the client receive and read the keyboard at the same time? How does yours do it?

**Answer:**  

1. **Why concurrent reading is necessary**:
   - The server sends asynchronous messages spontaneously at unpredictable times:
     - `ORDER_READY id=X` (when workers finish an order).
     - `ALERT LOW_STOCK ...` (when stock drops below 5).
   - If the client used a single thread sequentially reading from `System.in` and then reading from the socket, the client would freeze on keyboard input. Any `ORDER_READY` notification from the server would remain buffered in the socket buffer until the user pressed `Enter`.
   - Conversely, if the client blocked waiting for a server notification, the user would be unable to type commands like `menu` or `order`.
2. **How our client does it**:
   - In [`ConsoleApp.java`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/client/ConsoleApp.java) (and [`coffee_app.py`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/python/coffee_app.py)):
     - **Main Thread**: Runs an interactive loop reading user input from the keyboard (`BufferedReader` / `sys.stdin`), parses user commands, and transmits them over the socket output stream.
     - **Receiver Thread (Daemon)**: Concurrently blocks on the socket input stream reading incoming bytes from the server. Whenever a message arrives, it immediately prints it to `System.out` with an alert/notification prefix and reprints the interactive prompt (`client> `), keeping user interaction completely non-blocking.

---

## 5. Control Questions

### 1. What is the difference between the listening socket and the sockets returned by accept? How many of each does your server have with five clients and the provider?

**Answer:**  
- **Listening Socket (`ServerSocket`)**:
  - Bound to the server's public IP address and port (e.g. `0.0.0.0:8080`).
  - Its sole purpose is to listen for incoming connection requests and participate in the TCP 3-way handshake (`SYN`, `SYN-ACK`, `ACK`).
  - It does NOT transmit application payload data.
- **Accepted Socket (`Socket`)**:
  - Created by the OS kernel and returned by `accept()`.
  - Represents an established, dedicated point-to-point TCP connection between the server and one specific remote client.
  - Used for bidirectional payload transmission (`InputStream` and `OutputStream`).
- **Socket Count with 5 clients and 1 provider**:
  - **1 listening socket** (`ServerSocket` bound on port 8080).
  - **6 accepted sockets** (5 client sockets + 1 provider socket).
  - **Total**: $1 + 6 = 7$ sockets on the server.

---

### 2. Why is one send not one receive? How does your protocol deal with it?

**Answer:**  
- **Why one send is not one receive**:
  - TCP provides a continuous stream of bytes, not datagrams. It has no concept of application message boundaries.
  - The OS network stack splits and merges packets according to Maximum Transmission Unit (MTU), window sizes, and buffering algorithms (like Nagle's algorithm).
  - A single call to `send("ORDER coffee 2\n")` may be split across two network packets, requiring two `read()` calls on the receiving end.
  - Conversely, two calls to `send()` in quick succession may be coalesced into a single IP packet, received by a single `read()` call.
- **How our protocol deals with it**:
  - We use line-based framing with a delimiter character (`\n`).
  - [`MessageFramer`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/protocol/MessageFramer.java) maintains an internal accumulator buffer. It buffers incoming bytes until a `\n` is detected, slices off exactly one complete line, and leaves the remaining bytes in the buffer for the next message.

---

### 3. What does it mean when receive returns 0? And when it fails because the connection was reset?

**Answer:**  
- **When receive returns 0 (or -1 in Java `InputStream.read()`)**:
  - It signifies **End of File (EOF)**. The remote peer initiated a graceful shutdown of the connection by sending a TCP `FIN` packet. The remote side has closed its output stream and will send no further data.
- **When receive fails because the connection was reset (`ECONNRESET` / `SocketException: Connection reset`)**:
  - The connection was abruptly terminated. The remote peer sent a TCP `RST` (Reset) packet.
  - Common causes:
    1. The remote application crashed or was forcibly killed (`kill -9`).
    2. The remote process closed the socket while unread data remained in its socket receive buffer.
    3. An intermediate firewall or NAT router timed out and dropped the state table entry.

---

### 4. Where in your server is a producer-consumer pattern? Name the producers, the consumers and the queue between them.

**Answer:**  
The producer-consumer pattern coordinates order fulfillment:
- **Producers**: The `ClientHandler` threads. When a client sends a valid `ORDER` command, the client handler reserves stock, constructs an `Order` object, and enqueues it.
- **Consumers**: The `Worker` threads (one per CPU core). They continuously wait on the queue, dequeue the oldest order, and prepare it.
- **Queue between them**: [`OrderQueue`](file:///Users/dnedelea/University/Year 3/PR/Labs/Lab_2/src/main/java/lab2/server/OrderQueue.java), a thread-safe FIFO queue backed by a `LinkedList<Order>` guarded by a `ReentrantLock` and `Condition` variable (`notEmpty`). When the queue is empty, worker threads sleep on `notEmpty.await()`, consuming 0% CPU until a producer enqueues an order and signals `notEmpty.signal()`.

---

### 5. What does it cost when a thread waits for a client? What would change with 1000 clients?

**Answer:**  
- **Cost of a thread per client**:
  1. **Memory**: Each OS thread allocates a thread stack (typically 512 KB to 1 MB in Java). 1000 threads require $\approx 1\text{ GB}$ of RAM solely for thread stacks.
  2. **Kernel Structures**: Each thread requires kernel data structures (Task Control Block, page tables, thread local storage).
  3. **Context Switching Overhead**: When thousands of threads contend for CPU execution, the CPU spends significant cycles swapping registers, stack pointers, and invalidating CPU L1/L2 caches rather than executing application code.
- **What would change with 1,000 clients**:
  - The thread-per-client model (`one Thread per Socket`) breaks down. The JVM could encounter `java.lang.OutOfMemoryError: unable to create native thread`, and server performance would degrade severely.
  - **Modern Solution**: Use non-blocking I/O (NIO) with a multiplexer (`Selector` / `epoll` / `kqueue`) where a small pool of event-loop threads handles thousands of idle sockets, or utilize Java 21 Virtual Threads (`Thread.ofVirtual()`), which have tiny memory footprints ($\approx 1\text{ KB}$) and scale to millions of concurrent connections.

---

### 6. Explain step by step a race condition that could happen on your server without its locks.

**Answer:**  
Consider the `OrderQueue.enqueue()` and `OrderQueue.take()` operations without synchronization.
Suppose `queue` is implemented as an unsynchronized `LinkedList<Order>` with a single element remaining:
1. **Thread Worker 1** calls `take()`: checks `if (!queue.isEmpty())` $\rightarrow$ evaluates to `true`.
2. **Context Switch**: Worker 1 is pre-empted before calling `queue.removeFirst()`.
3. **Thread Worker 2** calls `take()`: checks `if (!queue.isEmpty())` $\rightarrow$ evaluates to `true`.
4. **Worker 2 executes `queue.removeFirst()`**: Removes the single element. `queue` is now empty.
5. **Worker 1 resumes execution**: Calls `queue.removeFirst()` on an empty `LinkedList`.
6. **Failure**: Worker 1 crashes with `java.util.NoSuchElementException`, terminating the worker thread permanently and degrading the coffee shop's preparation capacity.

---

### 7. What identifies one TCP connection? How can five clients on the same machine all be connected to the same port of the server?

**Answer:**  
- **What identifies a TCP connection**:
  A TCP connection is uniquely identified across the entire network by a **4-tuple**:
  $$\text{Connection ID} = (\text{Source IP}, \text{Source Port}, \text{Destination IP}, \text{Destination Port})$$
- **How five clients on the same machine connect to the same server port**:
  - Let the server be at `127.0.0.1:8080`.
  - When five client instances start on the same machine, the operating system assigns a unique **ephemeral port** (typically in the range 49152–65535) to each client socket:
    - Connection 1: `(127.0.0.1, 54101, 127.0.0.1, 8080)`
    - Connection 2: `(127.0.0.1, 54102, 127.0.0.1, 8080)`
    - Connection 3: `(127.0.0.1, 54103, 127.0.0.1, 8080)`
    - Connection 4: `(127.0.0.1, 54104, 127.0.0.1, 8080)`
    - Connection 5: `(127.0.0.1, 54105, 127.0.0.1, 8080)`
  - Although the Destination IP (`127.0.0.1`) and Destination Port (`8080`) are identical for all five connections, the **Source Port** is distinct for each.
  - When the server OS network stack receives a TCP segment, it inspects this 4-tuple to demultiplex the segment and deliver it to the exact socket buffer of the intended client.

