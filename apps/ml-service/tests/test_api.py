from __future__ import annotations

from fastapi.testclient import TestClient

from tests.conftest import sample_request


def test_health(client: TestClient):
    r = client.get("/api/v1/health")
    assert r.status_code == 200
    body = r.json()
    assert body["status"] == "ok"
    assert body["service"] == "netsentinel-ml-service"
    assert "timestamp" in body


def test_ready(client: TestClient):
    r = client.get("/api/v1/ready")
    assert r.status_code == 200
    body = r.json()
    assert body["model_loaded"] is True
    assert body["status"] == "ready"
    assert body["model_version"]


def test_models(client: TestClient):
    r = client.get("/api/v1/models")
    assert r.status_code == 200
    body = r.json()
    names = {m["name"] for m in body["models"]}
    assert "logs_only" in names
    assert "random_forest_multimodal" in names
    assert "isolation_forest_anomaly" in names
    assert body["default_model"]


def test_predict_contract(client: TestClient):
    r = client.post("/api/v1/predict", json=sample_request("link_failure"))
    assert r.status_code == 200
    body = r.json()
    for key in ["predicted_class", "ranked_candidates", "evidence", "feature_contributions", "model_version", "inference_timestamp", "limitations", "unknown"]:
        assert key in body
    assert isinstance(body["ranked_candidates"], list)
    assert body["ranked_candidates"][0]["score"] >= 0
    assert body["ranked_candidates"][0]["score"] <= 1
    assert "SIMULATED_OFFLINE" in " ".join(body["limitations"]) or "simulated" in " ".join(body["limitations"]).lower()


def test_explain_endpoint(client: TestClient):
    r = client.post("/api/v1/explain", json=sample_request("dns_failure"))
    assert r.status_code == 200
    body = r.json()
    assert body["evidence"]
    assert any("not a causal proof" in x.lower() for x in body["limitations"])


def test_anomaly_endpoint(client: TestClient):
    r = client.post("/api/v1/anomaly", json=sample_request("router_unavailable"))
    assert r.status_code == 200
    body = r.json()
    assert "is_anomaly" in body
    assert "anomaly_score" in body
    assert "threshold" in body


def test_train_disabled(client: TestClient):
    r = client.post("/api/v1/train")
    assert r.status_code == 403
    body = r.json()
    assert body["detail"]["code"] == "TRAINING_DISABLED"
