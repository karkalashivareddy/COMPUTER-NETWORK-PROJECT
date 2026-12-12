# ML Evaluation Results

> **Superseded / not accepted as a benchmark.** A later audit found that this recorded index split shares the same fault-specific four-of-five log-template families across train, validation and test. These historical values are retained to preserve provenance, but they are not evidence of generalization or a valid model comparison. The group-aware generator now keeps each class/template-family group in one split; the tracked dataset manifest, model artifacts and results have not yet been regenerated using that split. Do not present the scores below as model quality until new artifacts and a fresh evaluation are produced.

- Generated: 2026-12-11T06:19:16.799754+00:00
- Model version: `simulated-v1-seed-42`
- Dataset mode: `SIMULATED_OFFLINE` (simulated, offline-generated; not real network captures)
- Dataset manifest: `SIMULATED_OFFLINE`, 280 episodes; `episodes.csv` SHA-256 `bf3a5a5263425c4173e3c3a2ec77853595e2c43d67f995ed3176731f6c30eddc`
- Split counts: `{'train': 196, 'val': 42, 'test': 42}`
- Random state: `42`

## Leakage / split controls

- Episode-level split: train/val/test assigned per episode; no overlapping episodes.
- Forbidden model inputs excluded: `fault_class`, `label`, `ground_truth`, `scenario_id`, `episode_id`, `filename`, `file_path`, `split`, `seed`.
- Labels used only as training/evaluation targets offline.
- All splits reuse the same simulated fault-specific log template families and class-conditioned feature generator; this does not test unseen templates, devices, scenarios, or real-network distributions.

## Historical model comparison (contaminated test split; not accepted)

| Model | Accuracy | Macro P | Macro R | Macro F1 | Healthy FPR | Inference ms/sample |
|---|---:|---:|---:|---:|---:|---:|
| logs_only | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 0.3448 |
| random_forest_multimodal | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 6.2413 |
| xgboost_multimodal | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 1.0391 |

**Selected default model:** `logs_only`

**Comparison note:** Logs-only was best or tied-best on validation; model selection used validation only. Test results are reported separately and were not used to select the default.

## Per-class test metrics (selected/default candidates)

### logs_only

| Class | Precision | Recall | F1 | Support |
|---|---:|---:|---:|---:|
| healthy | 1.0000 | 1.0000 | 1.0000 | 6 |
| link_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| router_unavailable | 1.0000 | 1.0000 | 1.0000 | 6 |
| packet_loss | 1.0000 | 1.0000 | 1.0000 | 6 |
| high_latency | 1.0000 | 1.0000 | 1.0000 | 6 |
| dns_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| congestion | 1.0000 | 1.0000 | 1.0000 | 6 |

Confusion matrix labels: `healthy, link_failure, router_unavailable, packet_loss, high_latency, dns_failure, congestion`

```json
[[6, 0, 0, 0, 0, 0, 0], [0, 6, 0, 0, 0, 0, 0], [0, 0, 6, 0, 0, 0, 0], [0, 0, 0, 6, 0, 0, 0], [0, 0, 0, 0, 6, 0, 0], [0, 0, 0, 0, 0, 6, 0], [0, 0, 0, 0, 0, 0, 6]]
```

### random_forest_multimodal

| Class | Precision | Recall | F1 | Support |
|---|---:|---:|---:|---:|
| healthy | 1.0000 | 1.0000 | 1.0000 | 6 |
| link_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| router_unavailable | 1.0000 | 1.0000 | 1.0000 | 6 |
| packet_loss | 1.0000 | 1.0000 | 1.0000 | 6 |
| high_latency | 1.0000 | 1.0000 | 1.0000 | 6 |
| dns_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| congestion | 1.0000 | 1.0000 | 1.0000 | 6 |

Confusion matrix labels: `healthy, link_failure, router_unavailable, packet_loss, high_latency, dns_failure, congestion`

```json
[[6, 0, 0, 0, 0, 0, 0], [0, 6, 0, 0, 0, 0, 0], [0, 0, 6, 0, 0, 0, 0], [0, 0, 0, 6, 0, 0, 0], [0, 0, 0, 0, 6, 0, 0], [0, 0, 0, 0, 0, 6, 0], [0, 0, 0, 0, 0, 0, 6]]
```

### xgboost_multimodal

| Class | Precision | Recall | F1 | Support |
|---|---:|---:|---:|---:|
| healthy | 1.0000 | 1.0000 | 1.0000 | 6 |
| link_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| router_unavailable | 1.0000 | 1.0000 | 1.0000 | 6 |
| packet_loss | 1.0000 | 1.0000 | 1.0000 | 6 |
| high_latency | 1.0000 | 1.0000 | 1.0000 | 6 |
| dns_failure | 1.0000 | 1.0000 | 1.0000 | 6 |
| congestion | 1.0000 | 1.0000 | 1.0000 | 6 |

Confusion matrix labels: `healthy, link_failure, router_unavailable, packet_loss, high_latency, dns_failure, congestion`

```json
[[6, 0, 0, 0, 0, 0, 0], [0, 6, 0, 0, 0, 0, 0], [0, 0, 6, 0, 0, 0, 0], [0, 0, 0, 6, 0, 0, 0], [0, 0, 0, 0, 6, 0, 0], [0, 0, 0, 0, 0, 6, 0], [0, 0, 0, 0, 0, 0, 6]]
```

## Anomaly model (IsolationForest)

- Threshold (train p95 anomaly score): `0.000000`
- Test anomaly rate (total): `0.1429`
- Test anomaly rate (healthy): `0.0000`
- Test anomaly rate (fault): `0.1667`

## Limitations

- Metrics are from SIMULATED_OFFLINE data generated for this project; they do not represent real-network performance.
- Scores are not calibrated probabilities unless explicitly calibrated; current run sets calibrated=false.
- The anomaly model is an unsupervised supporting signal, not a causal root-cause detector.
- Real tcpdump/NetFlow/gNMI integration and live validation remain unverified.
