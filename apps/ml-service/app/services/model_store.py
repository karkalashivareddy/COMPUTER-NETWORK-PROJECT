from __future__ import annotations

import hashlib
import importlib.metadata
import json
import platform
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import joblib

from app.core.config import settings
from app.core.constants import ARTIFACT_FILES, FAULT_CLASSES, NUMERIC_FEATURES, TEXT_FEATURE


class ArtifactBundleError(RuntimeError):
    """A model bundle is missing, corrupt, or incompatible with this runtime."""


def evaluation_validity(metadata: dict[str, Any]) -> dict[str, Any]:
    """Classify whether stored benchmark metrics are usable evidence."""
    manifest = metadata.get("dataset_manifest")
    manifest = manifest if isinstance(manifest, dict) else {}
    if not manifest:
        return {
            "status": "unknown",
            "benchmark_usable": False,
            "reason": "Evaluation provenance is unavailable; no benchmark metrics can be treated as usable evidence.",
        }
    strategy = str(manifest.get("split_strategy", "")).lower()
    audit = metadata.get("template_family_overlap_audit")
    shared = audit.get("shared_family_counts") if isinstance(audit, dict) else None
    required_pairs = {"train_val", "train_test", "val_test"}
    if "template-family group split" not in strategy or not isinstance(shared, dict) or not required_pairs.issubset(shared):
        return {
            "status": "invalid",
            "benchmark_usable": False,
            "reason": "Legacy evaluation split reused fault-specific template families across partitions; stored test metrics are contaminated and must not be used as performance evidence.",
        }
    if any(
        not isinstance(counts, dict)
        or set(counts) != set(FAULT_CLASSES)
        or any(not isinstance(count, int) or count != 0 for count in counts.values())
        for counts in shared.values()
    ):
        return {
            "status": "invalid",
            "benchmark_usable": False,
            "reason": "Template-family overlap remains across evaluation partitions; stored test metrics must not be used as performance evidence.",
        }
    return {
        "status": "limited",
        "benchmark_usable": False,
        "reason": "Template families are grouped, but the SIMULATED_OFFLINE generator has only five families per class and the default held-out partitions contain one family with few episodes; this is not a statistically meaningful performance estimate.",
    }


@dataclass
class LoadedArtifacts:
    model_name: str
    model: Any
    metadata: dict[str, Any]
    anomaly_model: Any | None
    anomaly_metadata: dict[str, Any] | None


class ModelStore:
    def __init__(self, artifact_dir: Path | None = None):
        self.artifact_dir = (artifact_dir or settings.artifact_dir).resolve()
        self.loaded: LoadedArtifacts | None = None
        self.load_error: str | None = None
        self._lock = threading.RLock()

    def _safe_path(self, name: str) -> Path:
        path = (self.artifact_dir / name).resolve()
        if self.artifact_dir not in path.parents:
            raise ArtifactBundleError("Model artifact path is invalid")
        if not path.is_file():
            raise ArtifactBundleError("Model artifact bundle is incomplete")
        return path

    @staticmethod
    def _sha256(path: Path) -> str:
        digest = hashlib.sha256()
        with path.open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(chunk)
        return digest.hexdigest()

    def _verified_bundle(self, name: str) -> tuple[dict[str, Any], Path, Path]:
        manifest_path = self._safe_path("artifact_manifest.json")
        metadata_path = self._safe_path(ARTIFACT_FILES["metadata"])
        model_path = self._safe_path(ARTIFACT_FILES[name])
        anomaly_path = self._safe_path(ARTIFACT_FILES["isolation_forest_anomaly"])
        try:
            manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
            metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError, UnicodeDecodeError) as exc:
            raise ArtifactBundleError("Model artifact bundle metadata is invalid") from exc

        if manifest.get("schema_version") != 1 or not isinstance(manifest.get("files"), dict):
            raise ArtifactBundleError("Model artifact manifest is unsupported")
        if manifest.get("model_version") != metadata.get("model_version"):
            raise ArtifactBundleError("Model artifact version does not match its manifest")
        expected_python = manifest.get("python_minor")
        actual_python = ".".join(platform.python_version().split(".")[:2])
        if expected_python != actual_python:
            raise ArtifactBundleError("Model artifacts require a different Python minor version")

        self._validate_metadata_schema(metadata, name)

        # Verify every file named by the manifest before deserializing any pickle/joblib content.
        for filename, item in manifest["files"].items():
            if filename not in {ARTIFACT_FILES[k] for k in ARTIFACT_FILES if k != "metadata"} | {ARTIFACT_FILES["metadata"]}:
                raise ArtifactBundleError("Model artifact manifest contains an unsupported file")
            if not isinstance(item, dict) or not isinstance(item.get("sha256"), str):
                raise ArtifactBundleError("Model artifact manifest entry is invalid")
            path = self._safe_path(filename)
            if path.stat().st_size != item.get("bytes") or self._sha256(path) != item["sha256"]:
                raise ArtifactBundleError("Model artifact integrity check failed")
        required = {metadata_path.name, model_path.name, anomaly_path.name}
        if not required.issubset(manifest["files"]):
            raise ArtifactBundleError("Required model artifact is absent from the manifest")

        versions = manifest.get("runtime_versions", {})
        if not isinstance(versions, dict):
            raise ArtifactBundleError("Model artifact runtime manifest is invalid")
        for distribution, expected in versions.items():
            package = "scikit-learn" if distribution == "scikit_learn" else distribution
            try:
                actual = importlib.metadata.version(package)
            except importlib.metadata.PackageNotFoundError as exc:
                raise ArtifactBundleError("A required model runtime package is unavailable") from exc
            if actual != expected:
                raise ArtifactBundleError("Model artifacts require different dependency versions")
        return metadata, model_path, anomaly_path

    @staticmethod
    def _validate_metadata_schema(metadata: dict[str, Any], model_name: str) -> None:
        """Reject metadata that would make a loaded estimator disagree with runtime inputs."""
        feature_schema = metadata.get("feature_schema")
        if not isinstance(feature_schema, dict):
            raise ArtifactBundleError("Model artifact feature schema is missing")
        if feature_schema.get("numeric") != NUMERIC_FEATURES or feature_schema.get("text") != TEXT_FEATURE:
            raise ArtifactBundleError("Model artifact feature schema is incompatible")

        models = metadata.get("models")
        if not isinstance(models, dict):
            raise ArtifactBundleError("Model artifact model metadata is missing")
        classifier_names = {"logs_only", "random_forest_multimodal", "xgboost_multimodal"}
        for classifier_name in classifier_names.intersection(models):
            model_metadata = models[classifier_name]
            if not isinstance(model_metadata, dict):
                raise ArtifactBundleError("Model artifact class metadata is invalid")
            metrics = model_metadata.get("metrics")
            test_metrics = metrics.get("test") if isinstance(metrics, dict) else None
            confusion = test_metrics.get("confusion_matrix") if isinstance(test_metrics, dict) else None
            labels = confusion.get("labels") if isinstance(confusion, dict) else None
            if not isinstance(labels, list) or len(labels) != len(FAULT_CLASSES) or set(labels) != set(FAULT_CLASSES):
                raise ArtifactBundleError("Model artifact class list is incompatible")
            expected_features = [TEXT_FEATURE] if classifier_name == "logs_only" else [*NUMERIC_FEATURES, TEXT_FEATURE]
            if model_metadata.get("features") != expected_features:
                raise ArtifactBundleError("Model artifact classifier features are incompatible")

        anomaly_metadata = models.get("isolation_forest_anomaly")
        if not isinstance(anomaly_metadata, dict) or anomaly_metadata.get("features") != NUMERIC_FEATURES:
            raise ArtifactBundleError("Model artifact anomaly feature schema is incompatible")

        if model_name not in models:
            raise ArtifactBundleError("Selected model is absent from artifact metadata")

    def load(self, model_name: str | None = None) -> LoadedArtifacts:
        name = model_name or settings.model_name
        if name not in ARTIFACT_FILES or name in {"metadata", "isolation_forest_anomaly"}:
            raise ValueError("Unknown classifier model name")
        with self._lock:
            self.loaded = None
            try:
                metadata, model_path, anomaly_path = self._verified_bundle(name)
                # joblib uses pickle; only load after hash and pinned-runtime verification above.
                model = joblib.load(model_path)
                anomaly_model = joblib.load(anomaly_path)
                candidate = LoadedArtifacts(
                    model_name=name,
                    model=model,
                    metadata=metadata,
                    anomaly_model=anomaly_model,
                    anomaly_metadata=metadata.get("models", {}).get("isolation_forest_anomaly"),
                )
            except Exception as exc:
                self.load_error = "Model artifacts are missing, corrupt, or incompatible."
                if isinstance(exc, ArtifactBundleError):
                    raise
                raise ArtifactBundleError(self.load_error) from exc
            self.loaded = candidate
            self.load_error = None
            return candidate

    def ensure_loaded(self) -> LoadedArtifacts:
        with self._lock:
            if self.loaded is None:
                return self.load()
            return self.loaded

    def status(self) -> dict[str, Any]:
        with self._lock:
            loaded = self.loaded
            return {
                "model_loaded": loaded is not None,
                "model_name": loaded.model_name if loaded else settings.model_name,
                "model_version": loaded.metadata.get("model_version") if loaded else None,
                "error": self.load_error,
            }


model_store = ModelStore()
