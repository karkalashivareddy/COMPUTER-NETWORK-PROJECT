from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

FAULT_CLASSES = [
    "healthy",
    "link_failure",
    "router_unavailable",
    "packet_loss",
    "high_latency",
    "dns_failure",
    "congestion",
]

NUMERIC_FEATURES = [
    "link_down_count",
    "neighbor_loss_count",
    "packet_loss_pct",
    "latency_ms_p95",
    "jitter_ms",
    "queue_depth_pct",
    "dns_failure_rate",
    "retransmit_rate",
    "interface_error_rate",
    "route_change_count",
    "timeout_count",
    "availability_pct",
]


@dataclass
class Episode:
    episode_id: str
    fault_class: str
    seed: int
    split: str
    log_text: str
    # features
    link_down_count: int
    neighbor_loss_count: int
    packet_loss_pct: float
    latency_ms_p95: float
    jitter_ms: float
    queue_depth_pct: float
    dns_failure_rate: float
    retransmit_rate: float
    interface_error_rate: float
    route_change_count: int
    timeout_count: int
    availability_pct: float


def _clamp(v: float, lo: float, hi: float) -> float:
    return max(lo, min(hi, v))


def _log_templates(fault: str, rng: random.Random) -> str:
    common = [
        "monitor poll completed",
        "telemetry window aggregated",
        f"collector_id=collector-{rng.randint(1,5)}",
    ]
    by_fault = {
        "healthy": [
            "all links up",
            "ospf adjacency stable",
            "dns resolver responded",
            "latency within baseline",
            "no packet loss observed",
        ],
        "link_failure": [
            "interface eth1 link down",
            "carrier loss detected on uplink",
            "ospf neighbor lost on backbone link",
            "route withdrawn due to link down",
            "interface flap observed",
        ],
        "router_unavailable": [
            "router unreachable",
            "snmp poll timeout",
            "no route to host for management address",
            "device heartbeat missing",
            "control plane unreachable",
        ],
        "packet_loss": [
            "packet drops detected on forwarding path",
            "icmp echo reply missing",
            "retransmission increasing",
            "timeout waiting for ack",
            "flow experienced loss",
        ],
        "high_latency": [
            "latency threshold exceeded",
            "rtt p95 high",
            "slow response from gateway",
            "jitter increased",
            "application response delayed",
        ],
        "dns_failure": [
            "dns query timeout",
            "resolver returned servfail",
            "nxdomain for monitored record",
            "dns failure rate above threshold",
            "name resolution failed",
        ],
        "congestion": [
            "queue depth high",
            "interface queue full",
            "congestion detected on edge link",
            "bufferbloat symptoms observed",
            "dropped packets due to queue overflow",
        ],
    }
    msgs = common + rng.sample(by_fault[fault], k=min(4, len(by_fault[fault])))
    # add a small amount of benign noise but no labels
    noise = rng.choice(["bgp keepalive received", "syslog heartbeat", "config unchanged", "backup path available"])
    msgs.append(noise)
    rng.shuffle(msgs)
    return " | ".join(msgs)


def _features_for_fault(fault: str, rng: random.Random) -> dict[str, Any]:
    # Base healthy ranges
    f = {
        "link_down_count": 0,
        "neighbor_loss_count": 0,
        "packet_loss_pct": round(rng.uniform(0, 0.5), 3),
        "latency_ms_p95": round(rng.uniform(10, 60), 2),
        "jitter_ms": round(rng.uniform(1, 10), 2),
        "queue_depth_pct": round(rng.uniform(5, 35), 2),
        "dns_failure_rate": round(rng.uniform(0, 0.01), 4),
        "retransmit_rate": round(rng.uniform(0, 0.01), 4),
        "interface_error_rate": round(rng.uniform(0, 0.01), 4),
        "route_change_count": rng.randint(0, 1),
        "timeout_count": rng.randint(0, 1),
        "availability_pct": round(rng.uniform(99.5, 100.0), 3),
    }
    if fault == "link_failure":
        f.update({
            "link_down_count": rng.randint(1, 3),
            "neighbor_loss_count": rng.randint(1, 4),
            "packet_loss_pct": round(rng.uniform(5, 40), 3),
            "latency_ms_p95": round(rng.uniform(40, 180), 2),
            "route_change_count": rng.randint(2, 8),
            "timeout_count": rng.randint(1, 6),
            "availability_pct": round(rng.uniform(70, 98), 3),
            "interface_error_rate": round(rng.uniform(0.01, 0.2), 4),
        })
    elif fault == "router_unavailable":
        f.update({
            "neighbor_loss_count": rng.randint(1, 3),
            "packet_loss_pct": round(rng.uniform(20, 100), 3),
            "latency_ms_p95": round(rng.uniform(100, 500), 2),
            "timeout_count": rng.randint(5, 20),
            "availability_pct": round(rng.uniform(0, 40), 3),
            "route_change_count": rng.randint(1, 6),
            "retransmit_rate": round(rng.uniform(0.05, 0.5), 4),
        })
    elif fault == "packet_loss":
        f.update({
            "packet_loss_pct": round(rng.uniform(10, 45), 3),
            "latency_ms_p95": round(rng.uniform(60, 220), 2),
            "jitter_ms": round(rng.uniform(10, 60), 2),
            "retransmit_rate": round(rng.uniform(0.05, 0.4), 4),
            "timeout_count": rng.randint(3, 12),
            "availability_pct": round(rng.uniform(85, 99), 3),
            "interface_error_rate": round(rng.uniform(0.01, 0.15), 4),
        })
    elif fault == "high_latency":
        f.update({
            "packet_loss_pct": round(rng.uniform(0, 8), 3),
            "latency_ms_p95": round(rng.uniform(180, 900), 2),
            "jitter_ms": round(rng.uniform(20, 120), 2),
            "queue_depth_pct": round(rng.uniform(40, 85), 2),
            "timeout_count": rng.randint(1, 6),
            "availability_pct": round(rng.uniform(95, 99.9), 3),
            "retransmit_rate": round(rng.uniform(0.01, 0.1), 4),
        })
    elif fault == "dns_failure":
        f.update({
            "dns_failure_rate": round(rng.uniform(0.25, 1.0), 4),
            "timeout_count": rng.randint(2, 10),
            "latency_ms_p95": round(rng.uniform(20, 120), 2),
            "packet_loss_pct": round(rng.uniform(0, 5), 3),
            "availability_pct": round(rng.uniform(90, 100), 3),
            "route_change_count": rng.randint(0, 2),
        })
    elif fault == "congestion":
        f.update({
            "packet_loss_pct": round(rng.uniform(3, 25), 3),
            "latency_ms_p95": round(rng.uniform(120, 500), 2),
            "jitter_ms": round(rng.uniform(15, 90), 2),
            "queue_depth_pct": round(rng.uniform(80, 100), 2),
            "retransmit_rate": round(rng.uniform(0.03, 0.25), 4),
            "timeout_count": rng.randint(1, 8),
            "availability_pct": round(rng.uniform(92, 99.5), 3),
        })
    # Clamp/round
    f["packet_loss_pct"] = round(_clamp(f["packet_loss_pct"], 0, 100), 3)
    f["latency_ms_p95"] = round(_clamp(f["latency_ms_p95"], 1, 2000), 2)
    f["jitter_ms"] = round(_clamp(f["jitter_ms"], 0, 500), 2)
    f["queue_depth_pct"] = round(_clamp(f["queue_depth_pct"], 0, 100), 2)
    f["dns_failure_rate"] = round(_clamp(f["dns_failure_rate"], 0, 1), 4)
    f["retransmit_rate"] = round(_clamp(f["retransmit_rate"], 0, 1), 4)
    f["interface_error_rate"] = round(_clamp(f["interface_error_rate"], 0, 1), 4)
    f["availability_pct"] = round(_clamp(f["availability_pct"], 0, 100), 3)
    return f


def generate_episodes(episodes_per_class: int, seed: int) -> list[Episode]:
    rng = random.Random(seed)
    episodes: list[Episode] = []
    # create split assignment per class deterministically by episode index
    for fault in FAULT_CLASSES:
        for i in range(episodes_per_class):
            ep_seed = rng.randint(0, 2**31 - 1)
            erng = random.Random(ep_seed)
            # 70/15/15 by index
            if i < int(episodes_per_class * 0.7):
                split = "train"
            elif i < int(episodes_per_class * 0.85):
                split = "val"
            else:
                split = "test"
            features = _features_for_fault(fault, erng)
            log_text = _log_templates(fault, erng)
            episodes.append(Episode(
                episode_id=f"{fault}-{i:04d}",
                fault_class=fault,
                seed=ep_seed,
                split=split,
                log_text=log_text,
                **features,
            ))
    # deterministic order
    episodes.sort(key=lambda e: (e.fault_class, e.episode_id))
    return episodes


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def write_outputs(episodes: list[Episode], out_dir: Path, manifest_path: Path) -> dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    csv_path = out_dir / "episodes.csv"
    json_path = out_dir / "episodes.jsonl"

    fieldnames = ["episode_id", "fault_class", "seed", "split", "log_text"] + NUMERIC_FEATURES
    with csv_path.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=fieldnames)
        w.writeheader()
        for ep in episodes:
            w.writerow(asdict(ep))
    with json_path.open("w", encoding="utf-8") as f:
        for ep in episodes:
            f.write(json.dumps(asdict(ep), ensure_ascii=False) + "\n")

    manifest = {
        "schema_version": "1.0",
        "mode": "SIMULATED_OFFLINE",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "generator": "ml/preprocessing/generate_dataset.py",
        "description": "Simulated episode-level network telemetry/log templates for supervised fault classification. No real network captures.",
        "label_isolation": "Ground-truth labels are stored only in dataset files for offline training/evaluation; they are excluded from model feature inputs.",
        "split_strategy": "Deterministic per-class index split: 70% train, 15% val, 15% test. No overlapping episodes/windows.",
        "episodes_per_class": int(len(episodes) / len(FAULT_CLASSES)),
        "total_episodes": len(episodes),
        "classes": FAULT_CLASSES,
        "files": [
            {"path": str(csv_path.as_posix()), "sha256": sha256_file(csv_path), "bytes": csv_path.stat().st_size},
            {"path": str(json_path.as_posix()), "sha256": sha256_file(json_path), "bytes": json_path.stat().st_size},
        ],
        "class_counts": {c: sum(1 for e in episodes if e.fault_class == c) for c in FAULT_CLASSES},
        "split_counts": {s: sum(1 for e in episodes if e.split == s) for s in ["train", "val", "test"]},
    }
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate simulated NetSentinel ML dataset")
    parser.add_argument("--episodes-per-class", type=int, default=40)
    parser.add_argument("--seed", type=int, default=20260404)
    parser.add_argument("--out-dir", default="datasets/samples/generated")
    parser.add_argument("--manifest", default="datasets/manifests/simulated_episodes_v1.json")
    args = parser.parse_args()
    if args.episodes_per_class < 30:
        raise SystemExit("episodes-per-class must be >= 30")
    episodes = generate_episodes(args.episodes_per_class, args.seed)
    manifest = write_outputs(episodes, Path(args.out_dir), Path(args.manifest))
    print(json.dumps({"ok": True, "total_episodes": len(episodes), "manifest": args.manifest, "classes": manifest["class_counts"]}, indent=2))


if __name__ == "__main__":
    main()
