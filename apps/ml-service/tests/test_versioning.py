from __future__ import annotations

import pytest

from ml.training.versioning import resolve_model_version


def test_canonical_default_keeps_existing_model_version():
    assert resolve_model_version(
        generator_seed=20260404,
        episodes_per_class=40,
        model_random_state=42,
        dataset_schema_version="1.0",
    ) == "simulated-v1-seed-42"


def test_nondefault_model_version_records_data_and_schema_configuration():
    version = resolve_model_version(
        generator_seed=20260405,
        episodes_per_class=48,
        model_random_state=7,
        dataset_schema_version="1.1",
    )
    assert version == "sim-v1-data20260405-episodes48-model7-schema1_1"


def test_nondefault_configuration_rejects_misleading_fixed_version():
    with pytest.raises(ValueError, match="does not match"):
        resolve_model_version(
            generator_seed=20260405,
            episodes_per_class=40,
            model_random_state=42,
            dataset_schema_version="1.0",
            requested_version="simulated-v1-seed-42",
        )
