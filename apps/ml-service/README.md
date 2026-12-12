# NetSentinel ML Service

Self-contained Python/FastAPI service for NetSentinel AI fault classification, anomaly scoring, and explainability.

## Scope / honesty
- Trained on **SIMULATED_OFFLINE** episode-level telemetry/log templates generated in this repo.
- No real packet captures, NetFlow, gNMI, or production network telemetry are used by this service.
- Reported metrics come from `ml/evaluation/RESULTS.md` and `ml/evaluation/results.json` produced by the offline training script.
- Scores are model/rule fusion scores, **not calibrated probabilities** unless evaluation explicitly calibrates them (current run: `calibrated=false`).

## API (versioned)
- `GET /api/v1/health` - liveness
- `GET /api/v1/ready` - readiness (HTTP 503 unless a verified, compatible model bundle is loaded)
- `GET /api/v1/models` - model metadata/metrics summary
- `POST /api/v1/predict` - hybrid fault prediction
- `POST /api/v1/anomaly` - IsolationForest anomaly score
- `POST /api/v1/explain` - prediction + evidence/contributions (not causal proof)
- `POST /api/v1/train` - disabled unless `ML_ALLOW_TRAINING=true`; offline script is the supported path

## Setup (Python 3.13)
From the repository root:

```powershell
python -m venv apps/ml-service/.venv
.\apps\ml-service\.venv\Scripts\python -m pip install -r apps/ml-service/requirements.txt
```

## Prepare local model artifacts
This builds an episode-level simulated dataset in a temporary directory, verifies the dataset hash, trains the pinned model families with fixed seeds, and writes a checksum/runtime manifest beside the ignored joblib files. The evaluation report is generated from the run.

```powershell
.\apps\ml-service\.venv\Scripts\python ml/training/prepare_artifacts.py
```

Artifacts: `apps/ml-service/artifacts/*.joblib`, `model_metadata.json`, and `artifact_manifest.json`. The service checks SHA-256 hashes and exact dependency versions before loading joblib files. Never load artifacts from untrusted sources. Pass `--work-dir <path>` to retain generated training data for inspection.

## Container build
Build from repository root so the image can use the checked-in dataset generator and training code. The root Compose configuration uses this Dockerfile and produces the artifact bundle during image build. This does not collect or represent live network data.

## Run service
```powershell
cd C:\Users\karka\COMPUTER-NETWORK-PROJECT\apps\ml-service
.\.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

## Tests
```powershell
cd C:\Users\karka\COMPUTER-NETWORK-PROJECT\apps\ml-service
.\.venv\Scripts\python -m pytest -q
```

## Contract example
```json
POST /api/v1/predict
{
  "episode_id": "demo-1",
  "features": {
    "link_down_count": 1,
    "neighbor_loss_count": 1,
    "packet_loss_pct": 12.0,
    "latency_ms_p95": 120.0,
    "jitter_ms": 8.0,
    "queue_depth_pct": 30.0,
    "dns_failure_rate": 0.0,
    "retransmit_rate": 0.02,
    "interface_error_rate": 0.01,
    "route_change_count": 2,
    "timeout_count": 1,
    "availability_pct": 96.0
  },
  "log_messages": ["interface eth1 link down", "ospf neighbor lost on backbone link"],
  "topology_context": {"affected_links": ["r1-r2"]},
  "recent_events": ["carrier loss detected"]
}
```

## Limitations
- Simulated labels/classes only: healthy, link_failure, router_unavailable, packet_loss, high_latency, dns_failure, congestion.
- Ambiguous cases may return `unknown` (by design).
- Rule engine is deterministic but simple; it is not a full network reasoning engine.
- No SHAP deep explanations for the text pipeline; tree importances/template fallbacks are labeled.
- Training endpoint is intentionally restricted/disabled by default.
