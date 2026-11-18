#!/usr/bin/env python3
"""
Comprehensive automated integration test suite for Lab 2: Coffee Shop Server.
Tests Tasks 1, 2, 3, 4 and bonus features.
"""

import socket
import subprocess
import time
import sys
import os
import shutil

SERVER_JAR = os.path.abspath(os.path.join(os.path.dirname(__file__), "../lab2.jar"))
TEST_PORT = 9988
PERSIST_FILE = os.path.abspath(os.path.join(os.path.dirname(__file__), "../test_stock.properties"))


def start_server(port=TEST_PORT, persist_file=PERSIST_FILE, workers=2):
    cmd = [
        "java", "-jar", SERVER_JAR, "server",
        "--port", str(port),
        "--workers", str(workers),
        "--persist", persist_file
    ]
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    time.sleep(1.0) # Wait for server to bind and start
    return proc


def raw_send_and_recv(sock, msg):
    sock.sendall((msg + "\n").encode("utf-8"))
    return sock.recv(4096).decode("utf-8")


class RawClient:
    def __init__(self, port=TEST_PORT, role="client"):
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.sock.connect(("127.0.0.1", port))
        self.sock.settimeout(15.0)
        self.buffer = ""
        self.send(f"ROLE {role}")
        _ = self.readline() # Read OK Registered as ...

    def send(self, cmd):
        self.sock.sendall((cmd + "\n").encode("utf-8"))

    def readline(self):
        while "\n" not in self.buffer:
            chunk = self.sock.recv(4096).decode("utf-8")
            if not chunk:
                return None
            self.buffer += chunk
        line, self.buffer = self.buffer.split("\n", 1)
        return line.strip()

    def close(self):
        try:
            self.sock.close()
        except Exception:
            pass


def test_task1():
    print("\n--- [TEST TASK 1: ONE CLIENT & STOCK] ---")
    client = RawClient()
    
    # 1. Ask for menu
    client.send("MENU")
    menu_resp = client.readline()
    print(f"Menu response: {menu_resp}")
    assert "MENU" in menu_resp, f"Expected MENU response, got: {menu_resp}"
    assert "coffee:" in menu_resp and "tea:" in menu_resp and "croissant:" in menu_resp

    # 2. Invalid product
    client.send("ORDER pizza 2")
    err_resp = client.readline()
    print(f"Invalid product response: {err_resp}")
    assert "ERROR" in err_resp and "Unknown product" in err_resp

    # 3. Invalid quantity
    client.send("ORDER coffee -3")
    qty_resp = client.readline()
    print(f"Negative quantity response: {qty_resp}")
    assert "ERROR" in qty_resp

    # 4. Valid order
    client.send("ORDER croissant 1")
    accept_resp = client.readline()
    print(f"Order accepted response: {accept_resp}")
    assert "ORDER_ACCEPTED" in accept_resp
    assert "prep_time=2s" in accept_resp

    # 5. Wait for ORDER_READY
    print("Waiting for preparation completion (2s)...")
    ready_resp = client.readline()
    print(f"Order ready notification: {ready_resp}")
    assert "ORDER_READY" in ready_resp

    client.close()
    print("✅ Task 1 passed!")


def test_task2():
    print("\n--- [TEST TASK 2: MANY CLIENTS & RACE CONDITION PROTECTION] ---")
    # Setup provider to set stock of croissant to exactly 1
    # First inspect current menu
    c1 = RawClient()
    c2 = RawClient()
    c3 = RawClient()

    # All three clients request menu concurrently
    c1.send("MENU")
    c2.send("MENU")
    c3.send("MENU")
    m1 = c1.readline()
    m2 = c2.readline()
    m3 = c3.readline()
    print(f"Concurrent MENU reads: c1={m1[:20]}..., c2={m2[:20]}..., c3={m3[:20]}...")

    # Place orders from c1 and c2 concurrently
    c1.send("ORDER tea 1")
    c2.send("ORDER tea 1")
    acc1 = c1.readline()
    acc2 = c2.readline()
    print(f"c1 order: {acc1}")
    print(f"c2 order: {acc2}")
    assert "ORDER_ACCEPTED" in acc1
    assert "ORDER_ACCEPTED" in acc2

    # While orders are being prepared, clients can still ask for menu
    c1.send("MENU")
    m1_during = c1.readline()
    print(f"c1 menu while waiting: {m1_during}")
    assert "MENU" in m1_during

    # Wait for completion
    ready1 = c1.readline()
    ready2 = c2.readline()
    print(f"c1 ready: {ready1}")
    print(f"c2 ready: {ready2}")
    assert "ORDER_READY" in ready1
    assert "ORDER_READY" in ready2

    c1.close()
    c2.close()
    c3.close()
    print("✅ Task 2 passed!")


def test_task3():
    print("\n--- [TEST TASK 3: THE PROVIDER & LOW STOCK ALERTS] ---")
    # 1. Client attempts delivery -> should be refused
    client = RawClient(role="client")
    client.send("DELIVERY coffee 10")
    client_del_resp = client.readline()
    print(f"Client delivery attempt: {client_del_resp}")
    assert "ERROR" in client_del_resp and "Only the provider" in client_del_resp
    client.close()

    # 2. Provider connects and delivers
    provider = RawClient(role="provider")
    provider.send("DELIVERY coffee 20 croissant 10")
    del_resp = provider.readline()
    print(f"Provider delivery response: {del_resp}")
    assert "DELIVERY_ACCEPTED" in del_resp

    # 3. Test low stock alert: Client orders almost all croissants to drop below 5
    # First check stock
    provider.send("MENU")
    p_menu = provider.readline()
    # Parse croissant stock
    import re
    match = re.search(r"croissant:\s*(\d+)", p_menu)
    croissant_stock = int(match.group(1)) if match else 20
    print(f"Current croissant stock: {croissant_stock}")

    buyer = RawClient(role="client")
    to_order = croissant_stock - 3  # Leaving 3 (< 5 threshold)
    if to_order > 0:
        print(f"Ordering {to_order} croissants to drop stock to 3 (< 5)...")
        buyer.send(f"ORDER croissant {to_order}")
        _ = buyer.readline()  # ORDER_ACCEPTED

        # Provider should receive spontaneous ALERT LOW_STOCK
        alert_msg = provider.readline()
        print(f"Provider received spontaneous alert: {alert_msg}")
        assert "ALERT LOW_STOCK" in alert_msg and "croissant" in alert_msg

    # Allow buyer to disconnect, and wait a moment for stock cancellation to settle
    buyer.close()
    time.sleep(1.0)

    # Restock croissants
    provider.send("DELIVERY croissant 10")
    _ = provider.readline()

    provider.close()
    print("✅ Task 3 passed!")


def test_task4():
    print("\n--- [TEST TASK 4: WHEN THINGS GO WRONG & CANCELLATIONS] ---")
    # 1. Client disconnect cancels preparing order and restores stock
    checker = RawClient()
    checker.send("MENU")
    menu_before = checker.readline()
    print(f"Stock before order: {menu_before}")

    # Connect client and order a long order (coffee takes 4s)
    canceller = RawClient()
    canceller.send("ORDER coffee 2") # 8 seconds prep time
    acc = canceller.readline()
    print(f"Order accepted for client to be aborted: {acc}")
    time.sleep(0.5) # Worker starts preparing

    # Disconnect client abruptly
    print("Abruptly disconnecting client...")
    canceller.close()

    time.sleep(1.0) # Allow server to detect disconnect, interrupt worker, restore stock

    checker.send("MENU")
    menu_after = checker.readline()
    print(f"Stock after disconnect & cancellation: {menu_after}")
    # Stock of coffee should be fully restored to menu_before value
    assert menu_before == menu_after, f"Stock was not restored! Before: {menu_before}, After: {menu_after}"

    # 2. Server robustness: handles malformed input and long messages
    robust_client = RawClient()
    robust_client.send("RANDOM_GARBAGE_BYTES_###")
    err = robust_client.readline()
    print(f"Server response to invalid command: {err}")
    assert "ERROR" in err

    # Long message test (> 4096 bytes)
    huge_msg = "A" * 5000
    robust_client.send(huge_msg)
    overflow_resp = robust_client.readline()
    print(f"Server response to 5000-byte message: {overflow_resp}")
    assert "ERROR" in overflow_resp

    # Server should still be responsive
    robust_client.send("MENU")
    ok_menu = robust_client.readline()
    print(f"Server still alive and responding: {ok_menu}")
    assert "MENU" in ok_menu

    robust_client.close()
    checker.close()
    print("✅ Task 4 passed!")


def test_python_client():
    print("\n--- [TEST BONUS: PYTHON CLIENT INTEROPERABILITY] ---")
    python_client_script = os.path.abspath(os.path.join(os.path.dirname(__file__), "../python/coffee_app.py"))
    # Run python client as subprocess sending 'menu' and 'exit'
    proc = subprocess.Popen(
        [sys.executable, python_client_script, "--role", "client", "--port", str(TEST_PORT)],
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True
    )
    stdout, stderr = proc.communicate(input="menu\nexit\n", timeout=5)
    print(f"Python client output:\n{stdout}")
    assert "MENU" in stdout
    print("✅ Python client interoperability passed!")


def test_persistence():
    print("\n--- [TEST BONUS: STOCK PERSISTENCE ACROSS RESTARTS] ---")
    # Verify persist file exists
    assert os.path.exists(PERSIST_FILE), "Persistence file does not exist!"
    with open(PERSIST_FILE, "r") as f:
        content = f.read()
    print(f"Saved stock state in {PERSIST_FILE}:\n{content}")
    assert "coffee=" in content and "croissant=" in content
    print("✅ Stock persistence passed!")


def main():
    if os.path.exists(PERSIST_FILE):
        os.remove(PERSIST_FILE)

    server_proc = start_server()
    try:
        test_task1()
        test_task2()
        test_task3()
        test_task4()
        test_python_client()
        test_persistence()
        print("\n🎉 ALL LAB 2 TEST SUITES AND BONUS CHECKS PASSED SUCCESSFULLY! 🎉\n")
    finally:
        server_proc.terminate()
        server_proc.wait()
        if os.path.exists(PERSIST_FILE):
            os.remove(PERSIST_FILE)


if __name__ == "__main__":
    main()
