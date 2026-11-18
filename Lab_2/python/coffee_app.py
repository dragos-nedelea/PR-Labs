#!/usr/bin/env python3
"""
Coffee Shop Interactive Client / Provider in Python
Demonstrates multi-language interoperability (Bonus feature) using raw BSD sockets.
Complies strictly with socket API requirements: uses socket.socket directly.
"""

import socket
import sys
import threading
import argparse

MAX_BUFFER = 4096


class CoffeeApp:
    def __init__(self, role: str, host: str, port: int):
        self.role = role.lower()
        self.host = host
        self.port = port
        self.sock = None
        self.running = True
        self.lock = threading.Lock()

    def start(self):
        prompt = f"{self.role}> "
        print("=" * 50)
        print(f"  Coffee Shop Python {self.role.upper()} Console")
        print(f"  Connecting to {self.host}:{self.port}...")
        print("=" * 50)

        try:
            # Direct raw socket creation
            self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            self.sock.connect((self.host, self.port))
            
            # Send initial role declaration
            self.send_command(f"ROLE {self.role}")

            # Spawn background receiver thread
            receiver_thread = threading.Thread(
                target=self._receiver_loop, args=(prompt,), daemon=True
            )
            receiver_thread.start()

            self._print_help()

            # Interactive keyboard input loop
            while self.running:
                try:
                    sys.stdout.write(prompt)
                    sys.stdout.flush()
                    line = sys.stdin.readline()
                    if not line:
                        break
                    line = line.strip()
                    if not line:
                        continue

                    if line.lower() in ("help", "?"):
                        self._print_help()
                        continue

                    if line.lower() in ("quit", "exit"):
                        self.send_command("QUIT")
                        # Allow server response / pending messages to be printed
                        import time
                        time.sleep(0.1)
                        self.running = False
                        break

                    self.send_command(line)
                    # Brief pause to let response arrive before next prompt
                    import time
                    time.sleep(0.05)
                except (KeyboardInterrupt, EOFError):
                    break

        except Exception as e:
            print(f"\n[ERROR] Connection failed: {e}", file=sys.stderr)
        finally:
            self.close()

    def _receiver_loop(self, prompt: str):
        buffer = ""
        try:
            while self.running and self.sock:
                data = self.sock.recv(1024)
                if not data:
                    print("\n[SERVER DISCONNECT] Server closed the connection. Exiting.")
                    self.running = False
                    break

                buffer += data.decode("utf-8", errors="replace")
                while "\n" in buffer:
                    line, buffer = buffer.split("\n", 1)
                    line = line.strip()
                    if line:
                        self._handle_incoming_message(line, prompt)
        except Exception as e:
            if self.running:
                print(f"\n[CONNECTION LOST] Disconnected: {e}")
        finally:
            self.running = False
            sys.exit(0)

    def _handle_incoming_message(self, msg: str, prompt: str):
        if msg.startswith("ALERT LOW_STOCK"):
            print(f"\n🔔 [URGENT RESTOCK ALERT] {msg}")
        elif msg.startswith("ORDER_READY"):
            print(f"\n☕ [ORDER READY NOTIFICATION] {msg} - Please collect your order!")
        elif msg.startswith("ORDER_ACCEPTED"):
            print(f"\n✅ [ORDER ACCEPTED] {msg}")
        elif msg.startswith("ORDER_REFUSED"):
            print(f"\n❌ [ORDER REFUSED] {msg}")
        elif msg.startswith("DELIVERY_ACCEPTED"):
            print(f"\n📦 [DELIVERY CONFIRMED] {msg}")
        elif msg.startswith("ERROR"):
            print(f"\n⚠️ [ERROR] {msg}")
        else:
            print(f"\n<<< [SERVER] {msg}")
        sys.stdout.write(prompt)
        sys.stdout.flush()

    def send_command(self, cmd: str):
        with self.lock:
            if not self.sock or not self.running:
                return
            try:
                payload = (cmd + "\n").encode("utf-8")
                self.sock.sendall(payload)
            except Exception as e:
                print(f"\n[ERROR] Failed to send message: {e}", file=sys.stderr)
                self.running = False

    def _print_help(self):
        print("\nAvailable Commands:")
        if self.role == "provider":
            print("  menu                                 - View current stock")
            print("  delivery <item> <qty> [<item> <qty>] - Bring new products (e.g. delivery coffee 20 croissant 10)")
            print("  status                               - View server status")
            print("  help                                 - Show this help message")
            print("  exit / quit                          - Disconnect and exit")
        else:
            print("  menu                                 - View coffee shop menu & stock")
            print("  order <item> <qty> [<item> <qty>]    - Place order (e.g. order coffee 2 croissant 1)")
            print("  status                               - Check order queue status")
            print("  help                                 - Show this help message")
            print("  exit / quit                          - Disconnect and exit")
        print()

    def close(self):
        self.running = False
        if self.sock:
            try:
                self.sock.close()
            except Exception:
                pass


def main():
    parser = argparse.ArgumentParser(description="Coffee Shop Client / Provider")
    parser.add_argument("--role", choices=["client", "provider"], default="client", help="Role (client or provider)")
    parser.add_argument("--host", default="127.0.0.1", help="Server host (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8080, help="Server port (default: 8080)")
    args = parser.parse_args()

    app = CoffeeApp(role=args.role, host=args.host, port=args.port)
    app.start()


if __name__ == "__main__":
    main()
