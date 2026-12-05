"""Declared traffic generator for the NetSentinel lab.

Produces a steady, bounded HTTP + DNS load so telemetry has something real to
observe. It never targets anything outside the 10.10.0.0/16 lab range and the
rates are intentionally small.

Run inside traffic-gen:  python3 /opt/lab/traffic.py
"""

from __future__ import annotations

import random
import socket
import struct
import time

WEB_HOST = "10.10.20.20"
WEB_PORT = 80
DNS_HOST = "10.10.20.10"
DNS_PORT = 53
HTTP_INTERVAL_S = 2.0
DNS_INTERVAL_S = 5.0
SOCKET_TIMEOUT_S = 2.0


def http_once() -> None:
    try:
        with socket.create_connection((WEB_HOST, WEB_PORT), timeout=SOCKET_TIMEOUT_S) as sock:
            sock.sendall(
                b"GET / HTTP/1.1\r\nHost: web.netsentinel.lab\r\nConnection: close\r\n\r\n"
            )
            sock.recv(1024)
    except OSError:
        pass


def _dns_query(txid: int, name: str) -> bytes:
    labels = b"".join(bytes([len(part)]) + part.encode() for part in name.split("."))
    header = struct.pack("!HHHHHH", txid, 0x0100, 1, 0, 0, 0)
    return header + labels + b"\x00" + struct.pack("!HH", 1, 1)


def dns_once() -> None:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.settimeout(SOCKET_TIMEOUT_S)
            sock.sendto(_dns_query(random.randint(1, 65535), "web.netsentinel.lab"), (DNS_HOST, DNS_PORT))
            sock.recv(512)
    except OSError:
        pass


def main() -> None:
    print("traffic generator started", flush=True)
    next_http = time.monotonic()
    next_dns = time.monotonic()
    while True:
        now = time.monotonic()
        if now >= next_http:
            http_once()
            next_http = now + HTTP_INTERVAL_S
        if now >= next_dns:
            dns_once()
            next_dns = now + DNS_INTERVAL_S
        time.sleep(0.25)


if __name__ == "__main__":
    main()
