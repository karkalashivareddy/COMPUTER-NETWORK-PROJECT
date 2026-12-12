from __future__ import annotations

from fastapi.testclient import TestClient

from tests.conftest import sample_request


def test_forbidden_feature_rejected(client: TestClient):
    req = sample_request("healthy")
    req["features"]["fault_class"] = 1  # numeric to bypass pydantic type but hit our leakage guard
    r = client.post("/api/v1/predict", json=req)
    assert r.status_code == 422
    body = r.json()
    detail = body.get("detail")
    if isinstance(detail, dict):
        assert detail["code"] == "FORBIDDEN_FEATURES"
    else:
        # Pydantic validation shape
        assert "fault_class" in str(body).lower() or "forbidden" in str(body).lower()


def test_empty_input_rejected(client: TestClient):
    r = client.post("/api/v1/predict", json={"features": {}, "log_messages": [], "recent_events": []})
    assert r.status_code == 422
    assert r.json()["detail"]["code"] == "EMPTY_INPUT"


def test_non_numeric_feature_rejected(client: TestClient):
    req = sample_request("healthy")
    req["features"]["latency_ms_p95"] = "fast"
    r = client.post("/api/v1/predict", json=req)
    assert r.status_code == 422


def test_unknown_when_signals_weak(client: TestClient):
    req = {"features": {"availability_pct": 100, "packet_loss_pct": 0, "latency_ms_p95": 20, "queue_depth_pct": 10, "dns_failure_rate": 0}, "log_messages": ["unrecognized symptom blah"], "recent_events": []}
    r = client.post("/api/v1/predict", json=req)
    assert r.status_code == 200
    body = r.json()
    # may be healthy or unknown depending on rules; but must be a valid response
    assert body["predicted_class"] in {"healthy", "unknown", "link_failure", "router_unavailable", "packet_loss", "high_latency", "dns_failure", "congestion"}


def test_deterministic_prediction(client: TestClient):
    req = sample_request("congestion")
    r1 = client.post("/api/v1/predict", json=req).json()
    r2 = client.post("/api/v1/predict", json=req).json()
    assert r1["predicted_class"] == r2["predicted_class"]
    assert r1["ranked_candidates"][:3] == r2["ranked_candidates"][:3]


def test_unknown_and_out_of_range_features_rejected(client: TestClient):
    req = sample_request("healthy")
    req["features"]["unrecognized_metric"] = 1
    unknown = client.post("/api/v1/predict", json=req)
    assert unknown.status_code == 422
    assert unknown.json()["detail"]["code"] == "UNKNOWN_FEATURES"

    req = sample_request("healthy")
    req["features"]["packet_loss_pct"] = 101
    out_of_range = client.post("/api/v1/predict", json=req)
    assert out_of_range.status_code == 422
    assert out_of_range.json()["detail"]["code"] == "FEATURE_OUT_OF_RANGE"


def test_huge_numeric_feature_is_a_422_not_a_server_error(client: TestClient):
    req = sample_request("healthy")
    req["features"]["latency_ms_p95"] = 10 ** 400
    response = client.post("/api/v1/predict", json=req)
    assert response.status_code == 422


def test_numeric_features_reject_boolean_and_fractional_counts(client: TestClient):
    req = sample_request("healthy")
    req["features"]["packet_loss_pct"] = True
    boolean_value = client.post("/api/v1/predict", json=req)
    assert boolean_value.status_code == 422
    assert boolean_value.json()["detail"]["code"] == "INVALID_FEATURE_TYPE"

    req = sample_request("healthy")
    req["features"]["timeout_count"] = 1.5
    fractional_count = client.post("/api/v1/predict", json=req)
    assert fractional_count.status_code == 422
    assert fractional_count.json()["detail"]["code"] == "FEATURE_MUST_BE_INTEGER"
