from __future__ import annotations

import re


DEFAULT_DATA_SEED = 20260404
DEFAULT_EPISODES_PER_CLASS = 40
DEFAULT_MODEL_RANDOM_STATE = 42
DEFAULT_SCHEMA_VERSION = "1.0"
DEFAULT_MODEL_VERSION = "simulated-v1-seed-42"


def resolve_model_version(
    *,
    generator_seed: int,
    episodes_per_class: int,
    model_random_state: int,
    dataset_schema_version: str,
    requested_version: str | None = None,
) -> str:
    """Return a stable identity tied to bootstrap configuration; reject mismatches."""
    if episodes_per_class < 1:
        raise ValueError("episodes_per_class must be positive")
    if not dataset_schema_version:
        raise ValueError("dataset_schema_version must be present")

    if (
        generator_seed == DEFAULT_DATA_SEED
        and episodes_per_class == DEFAULT_EPISODES_PER_CLASS
        and model_random_state == DEFAULT_MODEL_RANDOM_STATE
        and dataset_schema_version == DEFAULT_SCHEMA_VERSION
    ):
        expected = DEFAULT_MODEL_VERSION
    else:
        schema_tag = re.sub(r"[^A-Za-z0-9]+", "_", dataset_schema_version).strip("_")
        expected = (
            f"sim-v1-data{generator_seed}-episodes{episodes_per_class}"
            f"-model{model_random_state}-schema{schema_tag}"
        )

    if requested_version is not None and requested_version != expected:
        raise ValueError(
            "Requested model version does not match the dataset seed, episode count, "
            "model random state, and dataset schema; use the derived version "
            f"'{expected}'."
        )
    return expected
