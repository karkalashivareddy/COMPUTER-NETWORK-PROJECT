# Model card — NetSentinel AI local simulated models

## Intended use

Educational offline experiments comparing the repository's logs-only and multimodal fault-classification pipeline and exercising a local inference API. This model card does not establish suitability for operational network changes.

## Data and training

Artifacts are generated locally by `ml/training/prepare_artifacts.py` from the tracked simulated episode generator. The 2026-12-11 run used 280 generated episodes (`SIMULATED_OFFLINE`), fixed seed 42 and deterministic per-class 70/15/15 episode splits (196 train, 42 validation, 42 test). Model weights are generated outputs and are not checked into Git. The image build is designed to reproduce the bundle from source; that container build is not yet verified.

## Model family and output

The service includes a logs-only logistic regression, multimodal Random Forest and XGBoost classifiers, plus Isolation Forest anomaly scoring. The default inference selection is logs-only. The API can combine model output with rule evidence. Returned scores are not calibrated probabilities; explanations are evidence/contribution summaries, not causal proof.

## Evaluation status

The tracked synthetic run reports 1.0 macro-F1 on its 42-episode held-out split for the listed classifiers. A later audit found train/validation/test overlap for the same fault-specific four-of-five log-template families. These scores are **superseded and not accepted as a benchmark**; they must not be read as evidence of generalization, real-network accuracy, or multimodal improvement. The generator now assigns complete template-family groups to one split, but tracked data, model artifacts and results have not yet been regenerated and reevaluated with that split. The resulting held-out support is small, so uncertainty and external-condition evaluation remain necessary.

## Safety, limitations and monitoring

Joblib is pickle-based. Load only trusted artifacts from the local, hash-verified, runtime-version-matched bundle. Missing, corrupt or incompatible models make readiness fail. The service does not use real captures or private datasets. Unknown/ambiguous real network behavior, distribution shift, stale topology and missing features can invalidate diagnosis. No real-network generalization, calibrated confidence, causal attribution, throughput target or production suitability is claimed.
