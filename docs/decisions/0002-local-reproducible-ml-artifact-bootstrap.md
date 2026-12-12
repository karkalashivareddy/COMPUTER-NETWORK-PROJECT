# ADR 0002: Build ML artifacts from tracked local training code

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The repository tracked model metadata but did not reliably provide ignored joblib weights to a clean image build. Joblib artifacts use pickle semantics, so downloading or loading untrusted weights is not an acceptable repair.

## Decision

Generate the current model artifacts from tracked training code and the versioned simulated dataset, using fixed training settings and a checksum manifest. Verify the manifest and dependency/model compatibility before loading artifacts. Keep runtime training disabled by default and return non-ready responses when required artifacts are missing or corrupt. Label the current training data `SIMULATED_OFFLINE`; do not claim real-world model performance from these generated episodes.

## Consequences

Clean local builds can produce weights without an ignored artifact directory, but training quality and generalization remain limited by the synthetic dataset. Bootstrap hashes, 23 ML tests, and container inference/readiness checks provide local reproducibility evidence; fresh-clone and broader evaluation gates remain open under NS-002/NS-018.
