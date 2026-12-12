"""Independent probe used to verify lab recovery.

Runs from a client container and reports facts, not intent. Emits a single JSON
object so scripts can store it as evidence.

  python3 /opt/lab/probe.py
"""

from __future__ import annotations

import json
import socket
import struct
import time

DNS_HOST = "10.10.20.10"
WEB_HOST = "10.10.20.20"
EXPECTED_WEB_ADDRESS = "10.10.20.20"
WEB_PORT = 80
NAME = "web.netsentinel.lab"
TIMEOUT_S = 2.0
SAMPLES = 5


def _query(txid: int, name: str) -> bytes:
    labels = b"".join(bytes([len(part)]) + part.encode() for part in name.split("."))
    header = struct.pack("!HHHHHH", txid, 0x0100, 1, 0, 0, 0)
    return header + labels + b"\x00" + struct.pack("!HH", 1, 1)


def _dns_answer(data: bytes) -> dict:
    if len(data) < 16:
        return {"ok": False, "error": "short_response", "answer_count": 0, "address": None}
    flags = struct.unpack("!H", data[2:4])[0]
    question_count = struct.unpack("!H", data[4:6])[0]
    answer_count = struct.unpack("!H", data[6:8])[0]
    address = socket.inet_ntoa(data[-4:]) if answer_count else None
    ok = bool(flags & 0x8000) and flags & 0x000F == 0 and question_count == 1 and answer_count > 0 and address == EXPECTED_WEB_ADDRESS
    return {"ok": ok, "answer_count": answer_count, "address": address}


def dns_probe() -> dict:
    started = time.perf_counter()
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.settimeout(TIMEOUT_S)
            sock.sendto(_query(0x1234, NAME), (DNS_HOST, 53))
            data, _ = sock.recvfrom(512)
        elapsed_ms = round((time.perf_counter() - started) * 1000, 2)
        return {**_dns_answer(data), "latency_ms": elapsed_ms}
    except OSError as exc:
        return {"ok": False, "error": type(exc).__name__}


def http_probe() -> dict:
    started = time.perf_counter()
    try:
        with socket.create_connection((WEB_HOST, WEB_PORT), timeout=TIMEOUT_S) as sock:
            sock.sendall(b"GET / HTTP/1.1\r\nHost: web.netsentinel.lab\r\nConnection: close\r\n\r\n")
            body = sock.recv(64)
        elapsed_ms = round((time.perf_counter() - started) * 1000, 2)
        return {"ok": body.startswith(b"HTTP/"), "latency_ms": elapsed_ms}
    except OSError as exc:
        return {"ok": False, "error": type(exc).__name__}


def tcp_samples() -> dict:
    latencies: list[float] = []
    failures = 0
    for _ in range(SAMPLES):
        started = time.perf_counter()
        try:
            with socket.create_connection((WEB_HOST, WEB_PORT), timeout=TIMEOUT_S):
                latencies.append((time.perf_counter() - started) * 1000)
        except OSError:
            failures += 1
    if not latencies:
        return {"connection_failure_pct": 100.0, "samples": SAMPLES}
    return {
        "connection_failure_pct": round(failures * 100.0 / SAMPLES, 1),
        "min_ms": round(min(latencies), 2),
        "avg_ms": round(sum(latencies) / len(latencies), 2),
        "max_ms": round(max(latencies), 2),
        "samples": SAMPLES,
    }


if __name__ == "__main__":
    print(
        json.dumps(
            {
                "probe": "netsentinel-lab",
                "probedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                "dns": dns_probe(),
                "http": http_probe(),
                "tcp": tcp_samples(),
            }
        ),
        flush=True,
    )
