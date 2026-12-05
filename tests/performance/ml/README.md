# ML Performance Smoke

This folder is for lightweight, reproducible ML performance checks (not production SLO claims).

## Inference latency smoke
Run after training artifacts exist:

```powershell
cd C:\Users\karka\COMPUTER-NETWORK-PROJECT
.\apps\ml-service\.venv\Scripts\python tests/performance/ml/inference_smoke.py
```

The script reports measured local inference latency over a fixed synthetic request set.
It does **not** claim production throughput.
