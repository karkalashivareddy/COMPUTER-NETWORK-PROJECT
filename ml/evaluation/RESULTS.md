# ML Evaluation Results

- Generated: 2026-12-05T06:14:34.339009+00:00
- Model version: `20261205T061434Z-sim-v1`
- Dataset mode: `SIMULATED_OFFLINE` (simulated, offline-generated; not real network captures)
- Dataset manifest: `datasets/manifests/simulated_episodes_v1.json`
- Random state: `42`

## Leakage / split controls

- Episode-level split: train/val/test assigned per episode; no overlapping episodes.
- Forbidden model inputs excluded: `fault_class`, `label`, `ground_truth`, `scenario_id`, `episode_id`, `filename`, `file_path`, `split`.
- Labels used only as training/evaluation targets offline.

## Model comparison (test split)

| Model | Accuracy | Macro P | Macro R | Macro F1 | Healthy FPR | Inference ms/sample |
|---|---:|---:|---:|---:|---:|---:|
| logs_only | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 0.2028 |
| random_forest_multimodal | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 2.0559 |
| xgboost_multimodal | 1.0000 | 1.0000 | 1.0000 | 1.0000 | 0.0000 | 0.3525 |

**Selected default model:** `logs_only`

**Comparison note:** Logs-only baseline was the best or tied-best model on this simulated dataset; no complex model gain was demonstrated.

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
