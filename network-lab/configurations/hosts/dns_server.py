"""Minimal authoritative DNS responder for the NetSentinel lab.

Serves A records for the declared lab names so probes have a real DNS target.
Standard library only; no external resolver and no recursion. Unknown names are
answered with NXDOMAIN instead of being forwarded, which keeps the lab isolated.

Run inside dns-srv:  python3 /opt/lab/dns_server.py
"""

from __future__ import annotations

import socket
import struct
import threading

BIND_HOST = "0.0.0.0"
BIND_PORT = 53

# Names are lower-case without the trailing dot.
A_RECORDS = {
    "dns.netsentinel.lab": "10.10.20.10",
    "web.netsentinel.lab": "10.10.20.20",
    "client-1.netsentinel.lab": "10.10.30.11",
    "client-2.netsentinel.lab": "10.10.30.12",
    "traffic-gen.netsentinel.lab": "10.10.30.50",
}

TYPE_A = 1
CLASS_IN = 1


def _read_name(data: bytes, offset: int) -> tuple[str, int]:
    labels: list[str] = []
    while True:
        length = data[offset]
        if length == 0:
            offset += 1
            break
        offset += 1
        labels.append(data[offset : offset + length].decode("ascii", "replace"))
        offset += length
    return ".".join(labels).lower(), offset


def _answer(data: bytes) -> bytes:
    if len(data) < 12:
        return b""
    txid = data[0:2]
    qname, q_end = _read_name(data, 12)
    # question = qname + qtype + qclass
    try:
        qtype, qclass = struct.unpack("!HH", data[q_end : q_end + 4])
    except struct.error:
        return b""
    question = data[12 : q_end + 4]

    ip = A_RECORDS.get(qname) if qtype == TYPE_A and qclass == CLASS_IN else None
    if ip is None:
        flags = 0x8183  # response, RD+RA, NXDOMAIN
        header = txid + struct.pack("!HHHHH", flags, 1, 0, 0, 0)
        return header + question

    flags = 0x8180  # response, RD+RA, NOERROR
    header = txid + struct.pack("!HHHHH", flags, 1, 1, 0, 0)
    answer = (
        b"\xc0\x0c"  # pointer to the question name
        + struct.pack("!HHIH", TYPE_A, CLASS_IN, 30, 4)
        + socket.inet_aton(ip)
    )
    return header + question + answer


def serve() -> None:
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind((BIND_HOST, BIND_PORT))
    print(f"dns_server listening on {BIND_HOST}:{BIND_PORT} for {len(A_RECORDS)} names", flush=True)
    while True:
        try:
            payload, peer = sock.recvfrom(512)
        except OSError as exc:  # pragma: no cover - defensive
            print(f"recv error: {exc}", flush=True)
            continue
        response = _answer(payload)
        if response:
            sock.sendto(response, peer)


if __name__ == "__main__":
    threading.current_thread().name = "dns-main"
    serve()
