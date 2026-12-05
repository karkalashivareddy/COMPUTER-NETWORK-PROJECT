# NetSentinel ML Service - Implementation Notes

## What was implemented
- FastAPI service under `apps/ml-service/app` with versioned contracts and endpoints (`/api/v1/health`, `/ready`, `/models`, `/predict`, `/anomaly`, `/explain`, `/train`).
- Pydantic request/response contracts for health/model info/prediction/anomaly/train/errors.
- Deterministic simulated dataset generator (`ml/preprocessing/generate_dataset.py`) producing episode-level labeled telemetry/logs for 7 classes.
- Offline training/evaluation script (`ml/training/train_models.py`) training logs-only Logistic Regression, RandomForest multimodal, XGBoost multimodal, and IsolationForest anomaly model.
- Hybrid inference: model scores + deterministic rules + topology context + contradiction evidence + unknown handling.
- Pytest suite for contracts, leakage guard, deterministic behavior, unknown/malformed input, anomaly, readiness.

## Actual measured results (this run)
- Dataset: 280 episodes total (40/class), mode `SIMULATED_OFFLINE`, manifest `datasets/manifests/simulated_episodes_v1.json`.
- Tests: `16 passed, 5 warnings in 4.08s` (`cd apps/ml-service; .\.venv\Scripts\python -m pytest -q`).
- Model test metrics (simulated data): logs-only / RF / XGBoost all accuracy 1.0, macro F1 1.0, healthy FPR 0.0. Selected default: `logs_only` (no complex-model gain demonstrated).
- Inference smoke (local FastAPI TestClient, 50 requests): p50 26.62 ms, p95 33.65 ms, mean 27.47 ms. Not production latency.

## Limitations / honesty
- Metrics are on SIMULATED_OFFLINE data only; perfect separability reflects synthetic generator patterns and must not be interpreted as real-network performance.
- Scores are not calibrated probabilities (`calibrated=false`).
- SHAP is not used for the deployed pipeline explanation path in this run; feature contributions use tree importances/template/rule fallbacks (labeled).
- Drain3 is installed as a compatible dependency but not used in the inference path.
- `POST /api/v1/train` is disabled by default and does not execute in-process training; use offline script.
- Real packet capture/NetFlow/gNMI/live-network validation is not implemented.
