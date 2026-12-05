from __future__ import annotations

import json
import statistics
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "apps" / "ml-service"))

from fastapi.testclient import TestClient
from app.main import create_app
from app.services.model_store import model_store


def main() -> None:
    model_store.artifact_dir = ROOT / "apps" / "ml-service" / "artifacts"
    model_store.loaded = None
    model_store.load_error = None
    app = create_app()
    payload = {
        "features": {
            "link_down_count": 1, "neighbor_loss_count": 1, "packet_loss_pct": 10.0, "latency_ms_p95": 120.0,
            "jitter_ms": 8.0, "queue_depth_pct": 40.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.02,
            "interface_error_rate": 0.01, "route_change_count": 1, "timeout_count": 1, "availability_pct": 95.0,
        },
        "log_messages": ["interface eth1 link down", "neighbor lost"],
        "recent_events": [],
        "topology_context": {"affected_links": ["r1-r2"]},
    }
    timings = []
    with TestClient(app) as client:
        # warmup
        for _ in range(5):
            r = client.post("/api/v1/predict", json=payload)
            r.raise_for_status()
        for _ in range(50):
            t0 = time.perf_counter()
            r = client.post("/api/v1/predict", json=payload)
            r.raise_for_status()
            timings.append((time.perf_counter() - t0) * 1000)
    out = {
        "mode": "local_testclient_smoke",
        "requests": len(timings),
        "p50_ms": statistics.median(timings),
        "p95_ms": statistics.quantiles(timings, n=20)[18],
        "mean_ms": statistics.mean(timings),
        "min_ms": min(timings),
        "max_ms": max(timings),
        "note": "Measured with FastAPI TestClient on local machine; not production network/service latency."
    }
    print(json.dumps(out, indent=2))


if __name__ == "__main__":
    main()
