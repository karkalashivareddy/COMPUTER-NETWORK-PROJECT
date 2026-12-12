from __future__ import annotations

import hashlib
import json
from pathlib import Path

from ml.preprocessing.generate_dataset import generate_episodes, write_outputs

import pandas as pd
import pytest

ROOT = Path(__file__).resolve().parents[3]
FORBIDDEN = {"fault_class", "label", "ground_truth", "scenario_id", "episode_id", "filename", "file_path", "split"}


def test_dataset_manifest_exists():
    manifest = ROOT / "datasets" / "manifests" / "simulated_episodes_v1.json"
    assert manifest.exists()
    data = json.loads(manifest.read_text(encoding="utf-8"))
    assert data["mode"] == "SIMULATED_OFFLINE"
    assert data["total_episodes"] >= 210
    assert set(data["classes"]) == {"healthy","link_failure","router_unavailable","packet_loss","high_latency","dns_failure","congestion"}


def test_dataset_no_overlap_and_has_splits(df: pd.DataFrame):
    train = set(df[df["split"] == "train"]["episode_id"])
    val = set(df[df["split"] == "val"]["episode_id"])
    test = set(df[df["split"] == "test"]["episode_id"])
    assert train.isdisjoint(val)
    assert train.isdisjoint(test)
    assert val.isdisjoint(test)
    assert len(train) > 0 and len(val) > 0 and len(test) > 0


def test_dataset_has_required_classes(df: pd.DataFrame):
    assert set(df["fault_class"].unique()) == {"healthy","link_failure","router_unavailable","packet_loss","high_latency","dns_failure","congestion"}
    counts = df["fault_class"].value_counts().to_dict()
    assert all(v >= 30 for v in counts.values())


def test_no_forbidden_feature_columns_used_by_model_schema():
    # model schema is defined in code constants
    from app.core.constants import NUMERIC_FEATURES, FORBIDDEN_FEATURES
    assert FORBIDDEN.issubset(set(FORBIDDEN_FEATURES))
    assert not FORBIDDEN.intersection(set(NUMERIC_FEATURES))
    assert "log_text" not in FORBIDDEN_FEATURES


def test_generator_reproduces_manifested_dataset_hash(tmp_path):
    first_dir = tmp_path / "first"
    second_dir = tmp_path / "second"
    first = write_outputs(generate_episodes(40, 20260404), first_dir, tmp_path / "first.json", 20260404)
    second = write_outputs(generate_episodes(40, 20260404), second_dir, tmp_path / "second.json", 20260404)
    first_hash = hashlib.sha256((first_dir / "episodes.csv").read_bytes()).hexdigest()
    second_hash = hashlib.sha256((second_dir / "episodes.csv").read_bytes()).hexdigest()
    assert first_hash == second_hash
    assert first_hash == next(item for item in first["files"] if Path(item["path"]).name == "episodes.csv")["sha256"]
    assert "template-family group split" in first["split_strategy"]
    assert first["group_definition"] == second["group_definition"]
    assert first["mode"] == "SIMULATED_OFFLINE"
    assert first["generator_seed"] == 20260404


def test_model_selection_uses_validation_not_test_metrics():
    from ml.training.train_models import select_model

    model_metas = {
        "logs_only": {"metrics": {"val": {"macro_f1": 0.8, "accuracy": 0.8}, "test": {"macro_f1": 0.2, "accuracy": 0.2}}},
        "random_forest_multimodal": {"metrics": {"val": {"macro_f1": 0.7, "accuracy": 0.7}, "test": {"macro_f1": 1.0, "accuracy": 1.0}}},
    }
    assert select_model(model_metas) == "logs_only"


def test_split_rejects_duplicate_episode_ids_and_unknown_splits(df):
    from ml.training.train_models import split_df

    duplicate = pd.concat([df, df.iloc[[0]]], ignore_index=True)
    with pytest.raises(ValueError, match="unique"):
        split_df(duplicate)
    invalid = df.copy()
    invalid.loc[invalid.index[0], "split"] = "holdout"
    with pytest.raises(ValueError, match="exactly"):
        split_df(invalid)


def test_training_dataset_rejects_unknown_labels_and_nonfinite_features(df, tmp_path):
    from ml.training.train_models import load_dataset

    source = tmp_path / "training.csv"
    df.to_csv(source, index=False)
    assert len(load_dataset(source)) == len(df)

    invalid = df.copy()
    invalid.loc[invalid.index[0], "fault_class"] = "unknown_label"
    invalid.to_csv(source, index=False)
    with pytest.raises(ValueError, match="supported fault classes"):
        load_dataset(source)

    invalid = df.copy()
    invalid.loc[invalid.index[0], "latency_ms_p95"] = float("inf")
    invalid.to_csv(source, index=False)
    with pytest.raises(ValueError, match="finite"):
        load_dataset(source)


def test_grouped_split_has_class_representation_and_no_family_overlap(df):
    from ml.training.train_models import audit_template_family_overlap, split_df, xy

    audit = audit_template_family_overlap(df)
    assert "four-of-five" in audit["family_definition"]
    assert all(count == 0 for pair in audit["shared_family_counts"].values() for count in pair.values())
    splits = split_df(df)
    assert all(set(part["fault_class"]) == set(df["fault_class"]) for part in splits.values())
    features, _ = xy(df, include_text=True, include_numeric=True)
    assert not {"episode_id", "fault_class", "seed", "split", "group_id", "template_family"}.intersection(features.columns)


def test_split_rejects_template_family_crossing_splits(df):
    from ml.training.train_models import split_df
    from ml.preprocessing.generate_dataset import template_family_key

    invalid = df.copy()
    first = invalid.iloc[0]
    family = template_family_key(first["fault_class"], first["log_text"])
    same_family = invalid[
        (invalid["fault_class"] == first["fault_class"])
        & invalid["log_text"].map(lambda text: template_family_key(first["fault_class"], text) == family)
    ]
    assert len(same_family) >= 2
    moved_index = same_family.index[0]
    source_split = invalid.at[moved_index, "split"]
    invalid.at[moved_index, "split"] = next(name for name in ("train", "val", "test") if name != source_split)
    with pytest.raises(ValueError, match="Template-family groups cross"):
        split_df(invalid)


def test_tracked_legacy_index_split_dataset_is_rejected(dataset_path):
    from ml.training.train_models import load_dataset, split_df

    legacy = load_dataset(dataset_path)
    with pytest.raises(ValueError, match="Template-family groups cross"):
        split_df(legacy)


def test_group_assignment_rejects_too_few_families_per_class(df):
    from ml.preprocessing.generate_dataset import assign_group_splits, template_family_key

    one_family_per_class = []
    seen_classes = set()
    for row in df.itertuples(index=False):
        if row.fault_class not in seen_classes:
            template_family_key(row.fault_class, row.log_text)
            seen_classes.add(row.fault_class)
            one_family_per_class.append(row)
    from ml.preprocessing.generate_dataset import Episode

    episodes = [Episode(**row._asdict()) for row in one_family_per_class]
    with pytest.raises(ValueError, match="at least three template families"):
        assign_group_splits(episodes, 20260404)


def test_group_assignment_boundary_three_families_produces_three_nonempty_splits(df):
    from ml.preprocessing.generate_dataset import Episode, assign_group_splits, template_family_key

    selected = []
    seen = set()
    families_per_class = {}
    for row in df.itertuples(index=False):
        family = template_family_key(row.fault_class, row.log_text)
        key = (row.fault_class, family)
        if key not in seen and families_per_class.get(row.fault_class, 0) < 3:
            seen.add(key)
            families_per_class[row.fault_class] = families_per_class.get(row.fault_class, 0) + 1
            selected.append(Episode(**row._asdict()))
    assert set(families_per_class.values()) == {3}
    assign_group_splits(selected, 314159)
    assert {episode.split for episode in selected} == {"train", "val", "test"}
    for fault in {episode.fault_class for episode in selected}:
        assert {episode.split for episode in selected if episode.fault_class == fault} == {"train", "val", "test"}
