from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import joblib

from app.core.config import settings
from app.core.constants import ARTIFACT_FILES, artifact_path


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

    def _safe_path(self, name: str) -> Path:
        path = artifact_path(self.artifact_dir, name).resolve()
        if self.artifact_dir not in path.parents and path != self.artifact_dir:
            raise ValueError("Artifact path escapes trusted artifact directory")
        if not path.exists():
            raise FileNotFoundError(f"Missing artifact: {path}")
        return path

    def load(self, model_name: str | None = None) -> LoadedArtifacts:
        name = model_name or settings.model_name
        if name not in ARTIFACT_FILES or name == "metadata":
            raise ValueError(f"Unknown model name: {name}")
        metadata_path = self._safe_path("metadata")
        model_path = self._safe_path(name)
        anomaly_path = self._safe_path("isolation_forest_anomaly")
        metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        model = joblib.load(model_path)
        anomaly_model = joblib.load(anomaly_path)
        anomaly_meta = metadata.get("models", {}).get("isolation_forest_anomaly")
        self.loaded = LoadedArtifacts(model_name=name, model=model, metadata=metadata, anomaly_model=anomaly_model, anomaly_metadata=anomaly_meta)
        self.load_error = None
        return self.loaded

    def ensure_loaded(self) -> LoadedArtifacts:
        if self.loaded is None:
            return self.load()
        return self.loaded

    def status(self) -> dict[str, Any]:
        return {
            "model_loaded": self.loaded is not None,
            "model_name": self.loaded.model_name if self.loaded else settings.model_name,
            "model_version": (self.loaded.metadata or {}).get("model_version") if self.loaded else None,
            "artifact_dir": str(self.artifact_dir),
            "error": self.load_error,
        }


model_store = ModelStore()
