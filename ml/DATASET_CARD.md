# Dataset card — simulated network episodes

**Mode:** `SIMULATED_OFFLINE`
**Generator:** `ml/preprocessing/generate_dataset.py`
**Manifest:** `datasets/manifests/simulated_episodes_v1.json`
**Observed generation run:** 2026-12-11, 280 episodes, seed 42.

## Composition

The local generator creates 40 episodes per class across healthy, link failure, router unavailable, packet loss, high latency, DNS failure and congestion. The tracked 2026-12-11 manifest records 196 train, 42 validation and 42 test episodes assigned by per-class index. Audit found identical class/template-family groups crossing those splits, so that tracked dataset is rejected by the updated trainer and its historical evaluation is not accepted. The generator now assigns complete fault/template-family groups to a single split; the tracked dataset, artifacts and results have not yet been regenerated from that code. Generated data are synthetic and are not private or live telemetry.

## Intended use and limitations

These episodes support deterministic software checks and exploratory offline comparisons. They are not captured from Containerlab or production networks. Even after group separation, only five template families per class exist, leaving few held-out examples; evaluation uncertainty is high and template wording may remain label-correlated. No real-network generalization or multimodal superiority claim is supported.

Do not use these records to claim live status, customer impact, real-world model accuracy, generalization, multimodal superiority or a verified recovery outcome. Keep mode and source labels visible whenever replay data appear.
