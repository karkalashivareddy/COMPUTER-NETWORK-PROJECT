from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor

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
    assert all(model["evaluation_validity"]["benchmark_usable"] is False for model in body["models"])
    assert all(model["evaluation_validity"]["status"] in {"invalid", "limited"} for model in body["models"])


def test_legacy_model_metrics_are_marked_invalid_in_api(client: TestClient):
    body = client.get("/api/v1/models").json()
    for model in body["models"]:
        validity = model["evaluation_validity"]
        assert validity["status"] == "invalid"
        assert validity["benchmark_usable"] is False
        assert "contaminated" in validity["reason"]
        # Keep raw values available as historical data, but accompany them with validity.
        assert "test" in model["metrics_summary"]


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


def test_ready_does_not_disclose_local_artifact_path(client: TestClient):
    response = client.get("/api/v1/ready")
    assert response.status_code == 200
    from app.core.config import settings

    assert response.json().get("artifact_path") is None
    assert str(settings.artifact_dir) not in response.text


def test_inference_body_limit_returns_413(client: TestClient):
    from app.core.config import settings

    payload = b"{" + (b" " * settings.max_request_bytes)
    response = client.post("/api/v1/predict", content=payload, headers={"content-type": "application/json"})
    assert response.status_code == 413
    assert response.json()["detail"]["code"] == "REQUEST_TOO_LARGE"


def test_validation_errors_do_not_echo_raw_input(client: TestClient):
    sensitive = "PRIVATE-INPUT-SENTINEL" + ("x" * 600)
    response = client.post("/api/v1/predict", json={"log_messages": [sensitive]})
    assert response.status_code == 422
    assert response.json()["detail"]["code"] == "INVALID_REQUEST"
    assert sensitive not in response.text


def test_concurrent_readiness_and_inference_requests(client: TestClient):
    from tests.conftest import sample_request

    def request(index: int):
        if index % 2:
            return client.get("/api/v1/ready")
        return client.post("/api/v1/predict", json=sample_request("link_failure"))

    with ThreadPoolExecutor(max_workers=8) as pool:
        responses = list(pool.map(request, range(16)))
    assert all(response.status_code == 200 for response in responses)
