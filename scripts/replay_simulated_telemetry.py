"""Replay the SIMULATED_OFFLINE episode dataset through the backend pipeline.

This script is for exercising ingestion, ClickHouse storage and the UI with
data that is explicitly labelled REPLAY + SIMULATED_OFFLINE. It never emits
LIVE telemetry and must not be used as live lab evidence.

Usage: python scripts/replay_simulated_telemetry.py --email <local-operator-email>
Set NETSENTINEL_REPLAY_PASSWORD or enter it at the secure prompt.

Requires the backend to be running and an account with ADMIN or OPERATOR role.
"""

from __future__ import annotations

import argparse
import getpass
import http.cookiejar
import json
import os
import sys
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

PROVENANCE = "SIMULATED_OFFLINE"

FAULT_TO_EVENT = {
    "healthy": ("INTERFACE", "INFO", "HEALTHY", "link healthy"),
    "link_failure": ("INTERFACE", "ERROR", "LINK_DOWN", "interface link down detected"),
    "router_unavailable": ("ROUTING", "CRITICAL", "UNREACHABLE", "routing process unavailable"),
    "packet_loss": ("PROBE", "WARNING", "PACKET_LOSS_OBSERVED", "packet loss above threshold"),
    "high_latency": ("PROBE", "WARNING", "LATENCY_OBSERVED", "latency above threshold"),
    "dns_failure": ("DNS", "ERROR", "DNS_RESOLUTION_FAILED", "dns resolution failure"),
    "congestion": ("INTERFACE", "WARNING", "CONGESTION_OBSERVED", "queue depth high"),
}

METRICS = {
    "packet_loss_pct": ("percent", "packet_loss_pct"),
    "latency_ms_p95": ("ms", "latency_ms_p95"),
    "jitter_ms": ("ms", "jitter_ms"),
    "queue_depth_pct": ("percent", "queue_depth_pct"),
    "retransmit_rate": ("ratio", "retransmit_rate"),
    "timeout_count": ("count", "timeout_count"),
    "availability_pct": ("percent", "availability_pct"),
}


class Client:
    def __init__(self, base_url: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.csrf_header = "X-XSRF-TOKEN"
        self.csrf_token = ""

    def _request(self, method: str, path: str, payload: dict | None = None) -> dict:
        data = json.dumps(payload).encode() if payload is not None else None
        request = urllib.request.Request(self.base_url + path, data=data, method=method)
        request.add_header("Accept", "application/json")
        if data is not None:
            request.add_header("Content-Type", "application/json")
        if self.csrf_token:
            request.add_header(self.csrf_header, self.csrf_token)
        try:
            with self.opener.open(request, timeout=30) as response:
                body = response.read().decode()
                return json.loads(body) if body else {}
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode(errors="replace")
            raise RuntimeError(f"{method} {path} -> HTTP {exc.code}: {detail}") from exc

    def bootstrap_csrf(self) -> None:
        csrf = self._request("GET", "/api/v1/auth/csrf")
        self.csrf_header = csrf.get("headerName", self.csrf_header)
        self.csrf_token = csrf.get("token", "")

    def login(self, email: str, password: str) -> None:
        self.bootstrap_csrf()
        session = self._request("POST", "/api/v1/auth/login", {"email": email, "password": password})
        if not session.get("authenticated"):
            raise RuntimeError(f"login failed: {session.get('message', 'unknown reason')}")

    def post(self, path: str, payload: dict) -> dict:
        return self._request("POST", path, payload)


def build_events(episode: dict, observed_at: datetime) -> list[dict]:
    fault = episode.get("fault_class", "healthy")
    category, severity, event_type, message = FAULT_TO_EVENT.get(fault, ("UNKNOWN", "INFO", "UNKNOWN", "unclassified episode"))
    text = episode.get("log_text", "")
    return [
        {
            "eventId": f"replay-{episode['episode_id']}-log",
            "sourceId": "replay-collector",
            "deviceId": "dev-access-r2",
            "interfaceId": "if-access-r2-eth1",
            "rawMessage": text,
            "observedAt": observed_at.isoformat().replace("+00:00", "Z"),
            "category": category,
            "protocol": "SYSLOG",
            "severity": severity,
            "eventType": event_type,
            "message": message,
            "attributes": {
                "episodeId": episode["episode_id"],
                "faultClass": fault,
                "datasetMode": PROVENANCE,
            },
        }
    ]


def build_measurements(episode: dict, observed_at: datetime) -> list[dict]:
    stamp = observed_at.isoformat().replace("+00:00", "Z")
    results = []
    for key, (unit, metric) in METRICS.items():
        value = episode.get(key)
        if value is None:
            continue
        results.append(
            {
                "deviceId": "dev-access-r2",
                "interfaceId": "if-access-r2-eth1",
                "metric": metric,
                "value": float(value),
                "unit": unit,
                "observedAt": stamp,
                "provenance": PROVENANCE,
                "mode": "REPLAY",
            }
        )
    return results


def load_episodes(path: Path, limit: int, offset: int) -> list[dict]:
    episodes: list[dict] = []
    with path.open(encoding="utf-8") as handle:
        for index, line in enumerate(handle):
            if index < offset:
                continue
            if len(episodes) >= limit:
                break
            line = line.strip()
            if line:
                episodes.append(json.loads(line))
    return episodes


def main() -> int:
    parser = argparse.ArgumentParser(description="Replay SIMULATED_OFFLINE episodes as REPLAY telemetry")
    parser.add_argument("--base-url", default="http://127.0.0.1:18088")
    parser.add_argument("--email", required=True)
    parser.add_argument(
        "--dataset",
        type=Path,
        default=Path(__file__).resolve().parents[1] / "datasets" / "samples" / "generated" / "episodes.jsonl",
    )
    parser.add_argument("--limit", type=int, default=50)
    parser.add_argument("--offset", type=int, default=0)
    parser.add_argument("--batch-size", type=int, default=100)
    args = parser.parse_args()

    password = os.environ.get("NETSENTINEL_REPLAY_PASSWORD")
    if not password:
        if not sys.stdin.isatty():
            parser.error("set NETSENTINEL_REPLAY_PASSWORD or run interactively for a secure password prompt")
        password = getpass.getpass("NetSentinel account password: ")

    if not args.dataset.is_file():
        print(f"dataset not found: {args.dataset}", file=sys.stderr)
        return 1

    episodes = load_episodes(args.dataset, args.limit, args.offset)
    if not episodes:
        print("no episodes loaded", file=sys.stderr)
        return 1

    client = Client(args.base_url)
    client.login(args.email, password)
    print(f"authenticated as {args.email}; replaying {len(episodes)} episodes as REPLAY/{PROVENANCE}")

    now = datetime.now(timezone.utc)
    events: list[dict] = []
    for index, episode in enumerate(episodes):
        observed_at = now - timedelta(seconds=(len(episodes) - index) * 5)
        events.extend(build_events(episode, observed_at))

    accepted = 0
    for start in range(0, len(events), args.batch_size):
        batch = events[start : start + args.batch_size]
        result = client.post(
            "/api/v1/telemetry/events",
            {
                "events": batch,
                "provenance": PROVENANCE,
                "mode": "REPLAY",
            },
        )
        accepted += int(result.get("accepted", 0))
        print(f"  events batch {start // args.batch_size + 1}: accepted={result.get('accepted')}")

    measurements = 0
    for index, episode in enumerate(episodes):
        observed_at = now - timedelta(seconds=(len(episodes) - index) * 5)
        for measurement in build_measurements(episode, observed_at):
            client.post("/api/v1/telemetry/measurements", measurement)
            measurements += 1

    print(f"done: events_accepted={accepted} measurements={measurements} experiment_association=none")
    print("Reminder: this data is REPLAY of a SIMULATED_OFFLINE dataset, not live lab evidence.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
