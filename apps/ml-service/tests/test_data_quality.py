from __future__ import annotations

import json
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parents[3]
FORBIDDEN = {"fault_class", "label", "ground_truth", "scenario_id", "episode_id", "filename", "file_path", "split"}


def test_dataset_manifest_exists():
    manifest = ROOT / "datasets" / "manifests" / "simulated_episodes_v1.json"
    assert manifest.exists()
    data = json.loads(manifest.read_text(encoding="utf-8"))
    assert data["mode"] == "SIMULATED_OFFLINE"
    assert data["total_episodes"] >= 210
    assert set(data["classes"]) == {"healthy","link_failure","router_unavailable","packet_loss","high_latency","dns_failure","congestion"}


def test_dataset_no_overlap_and_has_splits(df: pd.DataFrame):
    train = set(df[df["split"] == "train"]["episode_id"])
    val = set(df[df["split"] == "val"]["episode_id"])
    test = set(df[df["split"] == "test"]["episode_id"])
    assert train.isdisjoint(val)
    assert train.isdisjoint(test)
    assert val.isdisjoint(test)
    assert len(train) > 0 and len(val) > 0 and len(test) > 0


def test_dataset_has_required_classes(df: pd.DataFrame):
    assert set(df["fault_class"].unique()) == {"healthy","link_failure","router_unavailable","packet_loss","high_latency","dns_failure","congestion"}
    counts = df["fault_class"].value_counts().to_dict()
    assert all(v >= 30 for v in counts.values())


def test_no_forbidden_feature_columns_used_by_model_schema():
    # model schema is defined in code constants
    from app.core.constants import NUMERIC_FEATURES, FORBIDDEN_FEATURES
    assert FORBIDDEN.issubset(set(FORBIDDEN_FEATURES))
    assert not FORBIDDEN.intersection(set(NUMERIC_FEATURES))
    assert "log_text" not in FORBIDDEN_FEATURES
