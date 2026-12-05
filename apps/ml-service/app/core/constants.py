from __future__ import annotations

from pathlib import Path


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

TEXT_FEATURE = "log_text"
FORBIDDEN_FEATURES = {
    "fault_class",
    "label",
    "ground_truth",
    "scenario_id",
    "episode_id",
    "filename",
    "file_path",
    "split",
}

ARTIFACT_FILES = {
    "logs_only": "logs_only_logreg.joblib",
    "random_forest_multimodal": "random_forest_multimodal.joblib",
    "xgboost_multimodal": "xgboost_multimodal.joblib",
    "isolation_forest_anomaly": "isolation_forest_anomaly.joblib",
    "metadata": "model_metadata.json",
}


def artifact_path(artifact_dir: Path, name: str) -> Path:
    return artifact_dir / ARTIFACT_FILES[name]
