from __future__ import annotations

import hashlib
import json
import shutil
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import pytest
import joblib
from fastapi.testclient import TestClient

from app.services.model_store import ArtifactBundleError, ModelStore, model_store


def test_ready_reports_unavailable_model_store_as_service_unavailable(client: TestClient, tmp_path):
    previous_dir, previous_loaded, previous_error = model_store.artifact_dir, model_store.loaded, model_store.load_error
    try:
        model_store.artifact_dir = tmp_path
        model_store.loaded = None
        model_store.load_error = None
        response = client.get("/api/v1/ready")
        assert response.status_code == 503
        body = response.json()
        assert body["status"] == "not_ready"
        assert body["model_loaded"] is False
        assert str(tmp_path) not in response.text
        assert "artifact" in body["reason"].lower()
    finally:
        model_store.artifact_dir, model_store.loaded, model_store.load_error = previous_dir, previous_loaded, previous_error


def test_model_store_rejects_missing_manifest_without_loading(tmp_path):
    store = ModelStore(tmp_path)
    with pytest.raises(ArtifactBundleError, match="incomplete"):
        store.load("logs_only")
    assert store.loaded is None
    assert store.status()["model_loaded"] is False


def test_model_store_checks_hash_before_joblib_load(tmp_path):
    source = Path(__file__).resolve().parents[1] / "artifacts"
    for artifact in source.glob("*.joblib"):
        shutil.copy2(artifact, tmp_path / artifact.name)
    for filename in ("artifact_manifest.json", "model_metadata.json"):
        shutil.copy2(source / filename, tmp_path / filename)
    with (tmp_path / "logs_only_logreg.joblib").open("ab") as stream:
        stream.write(b"corrupt")

    store = ModelStore(tmp_path)
    with pytest.raises(ArtifactBundleError, match="integrity"):
        store.load("logs_only")
    assert store.loaded is None


@pytest.mark.parametrize("incompatible_field", ["feature_schema", "class_list"])
def test_model_store_rejects_rehashed_incompatible_metadata_before_joblib_load(tmp_path, monkeypatch, incompatible_field):
    source = Path(__file__).resolve().parents[1] / "artifacts"
    for artifact in source.glob("*.joblib"):
        shutil.copy2(artifact, tmp_path / artifact.name)
    for filename in ("artifact_manifest.json", "model_metadata.json"):
        shutil.copy2(source / filename, tmp_path / filename)

    metadata_path = tmp_path / "model_metadata.json"
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    if incompatible_field == "feature_schema":
        metadata["feature_schema"]["numeric"][0] = "wrong_feature_name"
    else:
        metadata["models"]["logs_only"]["metrics"]["test"]["confusion_matrix"]["labels"][0] = "unsupported_fault"
    metadata_path.write_text(json.dumps(metadata, indent=2), encoding="utf-8")

    manifest_path = tmp_path / "artifact_manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    manifest["files"][metadata_path.name] = {
        "sha256": hashlib.sha256(metadata_path.read_bytes()).hexdigest(),
        "bytes": metadata_path.stat().st_size,
    }
    manifest_path.write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    def unexpected_deserialization(_path):
        pytest.fail("Incompatible metadata must be rejected before deserializing joblib artifacts")

    monkeypatch.setattr(joblib, "load", unexpected_deserialization)
    store = ModelStore(tmp_path)
    with pytest.raises(ArtifactBundleError, match="schema|class list"):
        store.load("logs_only")
    assert store.loaded is None


def test_dockerfile_keeps_model_artifacts_read_only_for_runtime_user():
    dockerfile = Path(__file__).resolve().parents[1] / "Dockerfile"
    source = dockerfile.read_text(encoding="utf-8")
    assert "chown -R root:root /app/artifacts" in source
    assert "chmod -R a-w /app/artifacts" in source
    assert "chown -R app:app /app/app" in source
    assert "chown -R app:app /app\n" not in source


def test_concurrent_ensure_loaded_publishes_one_complete_model(tmp_path):
    source = Path(__file__).resolve().parents[1] / "artifacts"
    class CountingModelStore(ModelStore):
        def __init__(self, artifact_dir):
            super().__init__(artifact_dir)
            self.verification_count = 0
            self.count_lock = threading.Lock()

        def _verified_bundle(self, name):
            with self.count_lock:
                self.verification_count += 1
            time.sleep(0.02)
            return super()._verified_bundle(name)

    store = CountingModelStore(source)
    with ThreadPoolExecutor(max_workers=8) as pool:
        loaded = list(pool.map(lambda _index: store.ensure_loaded(), range(16)))

    assert store.verification_count == 1
    assert all(item is loaded[0] for item in loaded)
    assert loaded[0].model is not None
    assert loaded[0].anomaly_model is not None
    assert store.status()["model_loaded"] is True


def test_evaluation_validity_rejects_legacy_template_family_overlap():
    from app.services.model_store import evaluation_validity

    result = evaluation_validity({
        "dataset_manifest": {"split_strategy": "Deterministic per-class index split"},
    })
    assert result["status"] == "invalid"
    assert result["benchmark_usable"] is False
    assert "contaminated" in result["reason"]


def test_evaluation_validity_is_unknown_without_provenance():
    from app.services.model_store import evaluation_validity

    result = evaluation_validity({})
    assert result["status"] == "unknown"
    assert result["benchmark_usable"] is False


def test_evaluation_validity_marks_grouped_five_family_results_limited():
    from app.core.constants import FAULT_CLASSES
    from app.services.model_store import evaluation_validity

    result = evaluation_validity({
        "dataset_manifest": {"split_strategy": "Deterministic class-stratified template-family group split"},
        "template_family_overlap_audit": {
            "shared_family_counts": {
                pair: {fault: 0 for fault in FAULT_CLASSES}
                for pair in ("train_val", "train_test", "val_test")
            }
        },
    })
    assert result["status"] == "limited"
    assert result["benchmark_usable"] is False
    assert "five families per class" in result["reason"]
