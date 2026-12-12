from __future__ import annotations

import sys
from dataclasses import asdict
from pathlib import Path

import pandas as pd
import pytest
from fastapi.testclient import TestClient

# Make app importable
SERVICE_ROOT = Path(__file__).resolve().parents[1]
REPO_ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(SERVICE_ROOT))
sys.path.insert(0, str(REPO_ROOT))

from app.main import create_app
from app.services.model_store import model_store


@pytest.fixture(scope="session")
def dataset_path() -> Path:
    return REPO_ROOT / "datasets" / "samples" / "generated" / "episodes.csv"


@pytest.fixture(scope="session")
def df() -> pd.DataFrame:
    # Generate a deterministic, labeled SIMULATED_OFFLINE fixture so clean-clone
    # test runs do not silently skip split/data-quality coverage.
    from ml.preprocessing.generate_dataset import generate_episodes

    return pd.DataFrame(asdict(episode) for episode in generate_episodes(40, 20260404))


@pytest.fixture(scope="session")
def client() -> TestClient:
    # ensure artifacts loaded
    model_store.artifact_dir = SERVICE_ROOT / "artifacts"
    model_store.load_error = None
    model_store.loaded = None
    app = create_app()
    with TestClient(app) as c:
        yield c


def sample_request(fault: str = "link_failure") -> dict:
    base = {
        "healthy": {"packet_loss_pct": 0.1, "latency_ms_p95": 30.0, "jitter_ms": 2.0, "queue_depth_pct": 10.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.0, "interface_error_rate": 0.0, "route_change_count": 0, "timeout_count": 0, "availability_pct": 100.0, "link_down_count": 0, "neighbor_loss_count": 0},
        "link_failure": {"link_down_count": 1, "neighbor_loss_count": 2, "packet_loss_pct": 20.0, "latency_ms_p95": 120.0, "jitter_ms": 5.0, "queue_depth_pct": 20.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.05, "interface_error_rate": 0.05, "route_change_count": 3, "timeout_count": 2, "availability_pct": 90.0},
        "router_unavailable": {"link_down_count": 0, "neighbor_loss_count": 1, "packet_loss_pct": 80.0, "latency_ms_p95": 300.0, "jitter_ms": 10.0, "queue_depth_pct": 10.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.2, "interface_error_rate": 0.01, "route_change_count": 2, "timeout_count": 10, "availability_pct": 10.0},
        "packet_loss": {"link_down_count": 0, "neighbor_loss_count": 0, "packet_loss_pct": 25.0, "latency_ms_p95": 120.0, "jitter_ms": 25.0, "queue_depth_pct": 30.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.2, "interface_error_rate": 0.05, "route_change_count": 0, "timeout_count": 5, "availability_pct": 96.0},
        "high_latency": {"link_down_count": 0, "neighbor_loss_count": 0, "packet_loss_pct": 2.0, "latency_ms_p95": 450.0, "jitter_ms": 60.0, "queue_depth_pct": 70.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.03, "interface_error_rate": 0.0, "route_change_count": 0, "timeout_count": 2, "availability_pct": 99.0},
        "dns_failure": {"link_down_count": 0, "neighbor_loss_count": 0, "packet_loss_pct": 0.5, "latency_ms_p95": 40.0, "jitter_ms": 2.0, "queue_depth_pct": 10.0, "dns_failure_rate": 0.8, "retransmit_rate": 0.0, "interface_error_rate": 0.0, "route_change_count": 0, "timeout_count": 4, "availability_pct": 99.0},
        "congestion": {"link_down_count": 0, "neighbor_loss_count": 0, "packet_loss_pct": 10.0, "latency_ms_p95": 250.0, "jitter_ms": 40.0, "queue_depth_pct": 95.0, "dns_failure_rate": 0.0, "retransmit_rate": 0.1, "interface_error_rate": 0.01, "route_change_count": 0, "timeout_count": 2, "availability_pct": 98.0},
    }
    logs = {
        "healthy": ["all links up", "ospf adjacency stable"],
        "link_failure": ["interface eth1 link down", "ospf neighbor lost on backbone link"],
        "router_unavailable": ["router unreachable", "snmp poll timeout"],
        "packet_loss": ["packet drops detected", "timeout waiting for ack"],
        "high_latency": ["latency threshold exceeded", "rtt p95 high"],
        "dns_failure": ["dns query timeout", "nxdomain for monitored record"],
        "congestion": ["queue full", "congestion detected on edge link"],
    }
    return {"episode_id": f"test-{fault}", "features": base[fault], "log_messages": logs[fault], "topology_context": {"affected_links": ["r1-r2"] if fault == "link_failure" else []}, "recent_events": []}
