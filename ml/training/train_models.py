import argparse
import hashlib
import importlib.metadata
import json
import platform
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import joblib
import numpy as np
import pandas as pd
from sklearn.compose import ColumnTransformer
from sklearn.ensemble import IsolationForest, RandomForestClassifier
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, confusion_matrix, precision_recall_fscore_support
from sklearn.pipeline import Pipeline

# Make app.models.wrappers importable when running from repo root.
REPO_ROOT = Path(__file__).resolve().parents[2]
SERVICE_ROOT = REPO_ROOT / "apps" / "ml-service"
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))
if str(SERVICE_ROOT) not in sys.path:
    sys.path.insert(0, str(SERVICE_ROOT))

from app.models.wrappers import LabelEncodedClassifier  # noqa: E402
from ml.preprocessing.generate_dataset import FAULT_LOG_TEMPLATES, template_family_key
from ml.training.versioning import resolve_model_version

try:
    from xgboost import XGBClassifier
    HAS_XGB = True
except Exception:
    XGBClassifier = None  # type: ignore
    HAS_XGB = False

FAULT_CLASSES = ["healthy", "link_failure", "router_unavailable", "packet_loss", "high_latency", "dns_failure", "congestion"]
NUMERIC_FEATURES = [
    "link_down_count","neighbor_loss_count","packet_loss_pct","latency_ms_p95","jitter_ms","queue_depth_pct",
    "dns_failure_rate","retransmit_rate","interface_error_rate","route_change_count","timeout_count","availability_pct"
]
TEXT_FEATURE = "log_text"
FORBIDDEN = {"fault_class","label","ground_truth","scenario_id","episode_id","filename","file_path","split","seed"}


def load_dataset(path: Path) -> pd.DataFrame:
    df = pd.read_csv(path)
    missing = [c for c in NUMERIC_FEATURES + [TEXT_FEATURE, "fault_class", "split", "episode_id"] if c not in df.columns]
    if missing:
        raise ValueError(f"Dataset missing columns: {missing}")
    if set(df["fault_class"].dropna().astype(str)) != set(FAULT_CLASSES):
        raise ValueError("Dataset must contain exactly the supported fault classes")
    numeric = df[NUMERIC_FEATURES].apply(pd.to_numeric, errors="coerce")
    if numeric.isna().any().any() or not np.isfinite(numeric.to_numpy(dtype=float)).all():
        raise ValueError("Numeric training features must all be finite numbers")
    if df[TEXT_FEATURE].isna().any():
        raise ValueError("Log text must be present; use an empty string for no messages")
    return df


def assert_no_leakage(df: pd.DataFrame) -> None:
    bad = FORBIDDEN.intersection(set(NUMERIC_FEATURES + [TEXT_FEATURE]))
    if bad:
        raise ValueError(f"Forbidden features in model feature schema: {sorted(bad)}")


def split_df(df: pd.DataFrame) -> dict[str, pd.DataFrame]:
    if df["episode_id"].isna().any() or df["episode_id"].duplicated().any():
        raise ValueError("Episode identifiers must be present and unique across the dataset")
    expected_splits = {"train", "val", "test"}
    actual_splits = set(df["split"].dropna().astype(str))
    if actual_splits != expected_splits or df["split"].isna().any():
        raise ValueError(f"Dataset splits must be exactly {sorted(expected_splits)}")
    out = {split: df[df["split"] == split].copy() for split in sorted(expected_splits)}
    class_set = set(df["fault_class"].astype(str))
    for split, part in out.items():
        if part.empty:
            raise ValueError(f"Empty split: {split}")
        if set(part["fault_class"].astype(str)) != class_set:
            raise ValueError(f"Split {split} does not contain every dataset class")
    assert_template_family_groups_disjoint(df)
    return out


def assert_template_family_groups_disjoint(df: pd.DataFrame) -> None:
    """Reject evaluation datasets where a class/template family crosses splits."""
    required = {"fault_class", "split", TEXT_FEATURE}
    if not required.issubset(df.columns):
        raise ValueError(f"Grouped split validation requires columns: {sorted(required)}")
    groups_by_split: dict[str, set[tuple[str, tuple[str, ...]]]] = {
        name: set() for name in ("train", "val", "test")
    }
    for row in df[["fault_class", "split", TEXT_FEATURE]].itertuples(index=False, name=None):
        fault, split, text = row
        family = template_family_key(str(fault), str(text))
        if len(family) != 4:
            raise ValueError(
                f"Expected exactly four fault-specific templates for {fault}; found {len(family)}"
            )
        groups_by_split[str(split)].add((str(fault), family))
    for left, right in [("train", "val"), ("train", "test"), ("val", "test")]:
        overlap = groups_by_split[left] & groups_by_split[right]
        if overlap:
            examples = sorted((fault, list(family)) for fault, family in overlap)[:3]
            raise ValueError(
                f"Template-family groups cross {left}/{right} splits; grouped train/val/test required: {examples}"
            )


def audit_template_family_overlap(df: pd.DataFrame) -> dict[str, Any]:
    """Count shared four-of-five class-template combinations across saved splits."""
    required = {"fault_class", "split", TEXT_FEATURE}
    if not required.issubset(df.columns):
        raise ValueError(f"Template overlap audit requires columns: {sorted(required)}")
    split_names = ["train", "val", "test"]
    families_by_fault: dict[str, dict[str, set[tuple[str, ...]]]] = {}
    for fault, phrases in FAULT_LOG_TEMPLATES.items():
        fault_rows = df[df["fault_class"] == fault]
        families_by_fault[fault] = {}
        for split in split_names:
            texts = fault_rows.loc[fault_rows["split"] == split, TEXT_FEATURE].astype(str)
            families_by_fault[fault][split] = {
                tuple(sorted(phrase for phrase in phrases if phrase in text))
                for text in texts
            }
    shared_counts = {}
    for left, right, key in [("train", "val", "train_val"), ("train", "test", "train_test"), ("val", "test", "val_test")]:
        shared_counts[key] = {
            fault: len(families_by_fault[fault][left] & families_by_fault[fault][right])
            for fault in FAULT_LOG_TEMPLATES
        }
    return {
        "family_definition": "sorted tuple of fault-specific phrases from the generated four-of-five log template set",
        "groups_by_split": {
            split: {fault: len(families_by_fault[fault][split]) for fault in FAULT_LOG_TEMPLATES}
            for split in split_names
        },
        "shared_family_counts": shared_counts,
    }


def select_model(model_metas: dict[str, dict[str, Any]]) -> str:
    """Select using validation only; keep test metrics held out for final reporting."""
    candidates = []
    for name in ["logs_only", "random_forest_multimodal", "xgboost_multimodal"]:
        if name not in model_metas:
            continue
        validation = model_metas[name]["metrics"]["val"]
        candidates.append((name, validation["macro_f1"], validation["accuracy"]))
    if not candidates:
        raise ValueError("No classifier models were trained")
    return max(candidates, key=lambda item: (item[1], item[2]))[0]


def xy(df: pd.DataFrame, include_text: bool, include_numeric: bool) -> tuple[pd.DataFrame | pd.Series, pd.Series]:
    if include_text and not include_numeric:
        X = df[TEXT_FEATURE].fillna("").astype(str)
    else:
        cols: list[str] = []
        if include_numeric:
            cols.extend(NUMERIC_FEATURES)
        if include_text:
            cols.append(TEXT_FEATURE)
        X = df[cols].copy()
        forbidden_used = FORBIDDEN.intersection(set(X.columns))
        if forbidden_used:
            raise ValueError(f"Forbidden features in model input: {sorted(forbidden_used)}")
    y = df["fault_class"].astype(str)
    return X, y


def build_models(random_state: int) -> dict[str, Any]:
    models: dict[str, Any] = {}
    models["logs_only"] = Pipeline([
        ("tfidf", TfidfVectorizer(ngram_range=(1,2), min_df=1, max_features=5000)),
        ("clf", LogisticRegression(max_iter=1000, random_state=random_state, class_weight="balanced")),
    ])
    models["random_forest_multimodal"] = Pipeline([
        ("features", ColumnTransformer([
            ("num", "passthrough", NUMERIC_FEATURES),
            ("text", TfidfVectorizer(ngram_range=(1,2), min_df=1, max_features=3000), TEXT_FEATURE),
        ])),
        ("clf", RandomForestClassifier(n_estimators=300, random_state=random_state, class_weight="balanced_subsample", n_jobs=1)),
    ])
    if HAS_XGB:
        xgb_inner = Pipeline([
            ("features", ColumnTransformer([
                ("num", "passthrough", NUMERIC_FEATURES),
                ("text", TfidfVectorizer(ngram_range=(1,2), min_df=1, max_features=3000), TEXT_FEATURE),
            ])),
            ("clf", XGBClassifier(
                n_estimators=250,
                max_depth=4,
                learning_rate=0.08,
                subsample=0.9,
                colsample_bytree=0.9,
                reg_lambda=1.0,
                objective="multi:softprob",
                num_class=len(FAULT_CLASSES),
                eval_metric="mlogloss",
                random_state=random_state,
                tree_method="hist",
                n_jobs=1,
            )),
        ])
        models["xgboost_multimodal"] = LabelEncodedClassifier(xgb_inner, FAULT_CLASSES)
    return models


def evaluate(model: Any, X: pd.DataFrame | pd.Series, y: pd.Series) -> dict[str, Any]:
    t0 = time.perf_counter()
    pred = model.predict(X)
    dt_ms = (time.perf_counter() - t0) * 1000.0
    labels = FAULT_CLASSES
    acc = float(accuracy_score(y, pred))
    precision, recall, f1, support = precision_recall_fscore_support(y, pred, labels=labels, zero_division=0)
    macro_p, macro_r, macro_f1, _ = precision_recall_fscore_support(y, pred, average="macro", zero_division=0)
    cm = confusion_matrix(y, pred, labels=labels)
    healthy_mask = y == "healthy"
    healthy_total = int(healthy_mask.sum())
    healthy_fp = int(((y == "healthy") & (pred != "healthy")).sum())
    healthy_fpr = float(healthy_fp / healthy_total) if healthy_total else 0.0
    per_class = {}
    for i, label in enumerate(labels):
        per_class[label] = {
            "precision": float(precision[i]),
            "recall": float(recall[i]),
            "f1": float(f1[i]),
            "support": int(support[i]),
        }
    return {
        "accuracy": acc,
        "macro_precision": float(macro_p),
        "macro_recall": float(macro_r),
        "macro_f1": float(macro_f1),
        "healthy_false_positive_rate": healthy_fpr,
        "healthy_false_positives": healthy_fp,
        "healthy_total": healthy_total,
        "per_class": per_class,
        "confusion_matrix": {"labels": labels, "matrix": cm.tolist()},
        "inference_ms_total": dt_ms,
        "inference_ms_per_sample": dt_ms / max(1, len(y)),
        "n_samples": int(len(y)),
    }


def fit_and_eval(name: str, model: Any, splits: dict[str, pd.DataFrame]) -> dict[str, Any]:
    include_text = True
    include_numeric = name != "logs_only"
    X_train, y_train = xy(splits["train"], include_text=include_text, include_numeric=include_numeric)
    X_val, y_val = xy(splits["val"], include_text=include_text, include_numeric=include_numeric)
    X_test, y_test = xy(splits["test"], include_text=include_text, include_numeric=include_numeric)

    model.fit(X_train, y_train)
    metrics = {
        "train": evaluate(model, X_train, y_train),
        "val": evaluate(model, X_val, y_val),
        "test": evaluate(model, X_test, y_test),
    }
    return {
        "name": name,
        "task": "supervised_fault_classification",
        "feature_mode": "logs_only" if name == "logs_only" else "numeric_plus_log_text",
        "features": [TEXT_FEATURE] if name == "logs_only" else NUMERIC_FEATURES + [TEXT_FEATURE],
        "metrics": metrics,
        "calibrated": False,
    }


def train_anomaly(splits: dict[str, pd.DataFrame], random_state: int) -> tuple[Any, dict[str, Any]]:
    X_train = splits["train"][NUMERIC_FEATURES].copy()
    model = IsolationForest(n_estimators=200, contamination=0.05, random_state=random_state)
    model.fit(X_train)
    train_scores = -model.decision_function(X_train)
    threshold = float(np.quantile(train_scores, 0.95))
    def eval_split(df: pd.DataFrame) -> dict[str, Any]:
        X = df[NUMERIC_FEATURES]
        scores = -model.decision_function(X)
        preds = scores >= threshold
        healthy = df["fault_class"] == "healthy"
        return {
            "n_samples": int(len(df)),
            "threshold": threshold,
            "anomaly_rate_total": float(preds.mean()),
            "anomaly_rate_healthy": float(preds[healthy].mean()) if healthy.any() else None,
            "anomaly_rate_fault": float(preds[~healthy].mean()) if (~healthy).any() else None,
            "score_mean": float(scores.mean()),
            "score_p95": float(np.quantile(scores, 0.95)),
        }
    meta = {
        "name": "isolation_forest_anomaly",
        "task": "unsupervised_anomaly_detection",
        "features": NUMERIC_FEATURES,
        "threshold": threshold,
        "metrics": {s: eval_split(splits[s]) for s in ["train", "val", "test"]},
        "notes": [
            "Unsupervised anomaly baseline on numeric telemetry only.",
            "Threshold set to 95th percentile of train anomaly scores (higher = more anomalous).",
            "Not a root-cause classifier; used as supporting signal.",
        ],
    }
    return model, meta


def save_artifacts(out_dir: Path, models: dict[str, Any], model_metas: dict[str, Any], anomaly_model: Any, anomaly_meta: dict[str, Any], dataset_manifest: dict[str, Any], random_state: int, model_version: str) -> dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    joblib.dump(models["logs_only"], out_dir / "logs_only_logreg.joblib")
    joblib.dump(models["random_forest_multimodal"], out_dir / "random_forest_multimodal.joblib")
    if "xgboost_multimodal" in models:
        joblib.dump(models["xgboost_multimodal"], out_dir / "xgboost_multimodal.joblib")
    joblib.dump(anomaly_model, out_dir / "isolation_forest_anomaly.joblib")

    metadata = {
        "model_version": model_version,
        "trained_at": datetime.now(timezone.utc).isoformat(),
        "dataset_mode": "SIMULATED_OFFLINE",
        "dataset_manifest": dataset_manifest,
        "random_state": random_state,
        "evaluation_limitations": [
            "Train/validation/test are grouped by fault class and four-of-five phrase family; each class has only five possible generated families. At the default 40 episodes per class, validation and test each contain one family and only a few episodes, which is not a statistically meaningful performance holdout.",
            "All splits use the same SIMULATED_OFFLINE generator and class-conditioned feature ranges; results do not test new template families, devices, scenarios, or real-network distributions.",
        ],
        "feature_schema": {"numeric": NUMERIC_FEATURES, "text": TEXT_FEATURE},
        "forbidden_features": sorted(list(FORBIDDEN)),
        "models": {
            **model_metas,
            "isolation_forest_anomaly": anomaly_meta,
        },
        "environment": {
            "python": platform.python_version(),
            "platform": platform.platform(),
        },
    }
    (out_dir / "model_metadata.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    return metadata


def write_results(results_path: Path, json_path: Path, metadata: dict[str, Any], selected: str, comparison_note: str) -> None:
    results_path.parent.mkdir(parents=True, exist_ok=True)
    json_path.write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    lines = []
    lines.append("# ML Evaluation Results")
    lines.append("")
    lines.append(f"- Generated: {metadata['trained_at']}")
    lines.append(f"- Model version: `{metadata['model_version']}`")
    lines.append(f"- Dataset mode: `{metadata['dataset_mode']}` (simulated, offline-generated; not real network captures)")
    manifest = metadata["dataset_manifest"]
    csv_entry = next((item for item in manifest.get("files", []) if Path(item.get("path", "")).name == "episodes.csv"), None)
    if csv_entry:
        lines.append(f"- Dataset manifest: `{manifest.get('mode', 'unknown')}`, {manifest.get('total_episodes', 0)} episodes; `episodes.csv` SHA-256 `{csv_entry.get('sha256', 'unknown')}`")
        lines.append(f"- Split counts: `{manifest.get('split_counts', {})}`")
    else:
        lines.append("- Dataset manifest: unavailable or missing episodes.csv hash")
    lines.append(f"- Random state: `{metadata['random_state']}`")
    lines.append("")
    lines.append("## Leakage / split controls")
    lines.append("")
    lines.append("- Episodes are partitioned by fault-class/template-family groups; no episode or four-of-five template family crosses train/validation/test.")
    lines.append("- Forbidden model inputs excluded: `fault_class`, `label`, `ground_truth`, `scenario_id`, `episode_id`, `filename`, `file_path`, `split`, `seed`.")
    lines.append("- Labels used only as training/evaluation targets offline.")
    audit = metadata.get("template_family_overlap_audit")
    if audit:
        shared = audit["shared_family_counts"]
        lines.append("- Audited shared family counts across split pairs (expected all zero): `" + str(shared) + "`.")
    lines.append("- The generator has only five possible phrase families per class; at the default 40 episodes per class, each held-out split contains only one family and a few episodes. These results are not statistically meaningful performance estimates and do not test new devices, scenarios, or real-network distributions.")
    lines.append("")
    lines.append("## Model comparison (test split)")
    lines.append("")
    lines.append("| Model | Accuracy | Macro P | Macro R | Macro F1 | Healthy FPR | Inference ms/sample |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for name in ["logs_only", "random_forest_multimodal", "xgboost_multimodal"]:
        m = metadata["models"].get(name)
        if not m:
            continue
        t = m["metrics"]["test"]
        lines.append(f"| {name} | {t['accuracy']:.4f} | {t['macro_precision']:.4f} | {t['macro_recall']:.4f} | {t['macro_f1']:.4f} | {t['healthy_false_positive_rate']:.4f} | {t['inference_ms_per_sample']:.4f} |")
    lines.append("")
    lines.append(f"**Selected default model:** `{selected}`")
    lines.append("")
    lines.append(f"**Comparison note:** {comparison_note}")
    lines.append("")
    lines.append("## Per-class test metrics (selected/default candidates)")
    lines.append("")
    for name in ["logs_only", "random_forest_multimodal", "xgboost_multimodal"]:
        m = metadata["models"].get(name)
        if not m: continue
        lines.append(f"### {name}")
        lines.append("")
        lines.append("| Class | Precision | Recall | F1 | Support |")
        lines.append("|---|---:|---:|---:|---:|")
        for cls, v in m["metrics"]["test"]["per_class"].items():
            lines.append(f"| {cls} | {v['precision']:.4f} | {v['recall']:.4f} | {v['f1']:.4f} | {v['support']} |")
        lines.append("")
        cm = m["metrics"]["test"]["confusion_matrix"]
        lines.append("Confusion matrix labels: `" + ", ".join(cm["labels"]) + "`")
        lines.append("")
        lines.append("```json")
        lines.append(json.dumps(cm["matrix"]))
        lines.append("```")
        lines.append("")
    an = metadata["models"]["isolation_forest_anomaly"]
    lines.append("## Anomaly model (IsolationForest)")
    lines.append("")
    lines.append(f"- Threshold (train p95 anomaly score): `{an['threshold']:.6f}`")
    lines.append(f"- Test anomaly rate (total): `{an['metrics']['test']['anomaly_rate_total']:.4f}`")
    lines.append(f"- Test anomaly rate (healthy): `{an['metrics']['test']['anomaly_rate_healthy']:.4f}`")
    lines.append(f"- Test anomaly rate (fault): `{an['metrics']['test']['anomaly_rate_fault']:.4f}`")
    lines.append("")
    lines.append("## Limitations")
    lines.append("")
    lines.append("- Metrics are from SIMULATED_OFFLINE data generated for this project; they do not represent real-network performance.")
    lines.append("- Scores are not calibrated probabilities unless explicitly calibrated; current run sets calibrated=false.")
    lines.append("- The anomaly model is an unsupervised supporting signal, not a causal root-cause detector.")
    lines.append("- Real tcpdump/NetFlow/gNMI integration and live validation remain unverified.")
    results_path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_artifact_manifest(out_dir: Path, metadata: dict[str, Any]) -> dict[str, Any]:
    """Write hashes and runtime versions required to safely load joblib files."""
    files = [*sorted(out_dir.glob("*.joblib")), out_dir / "model_metadata.json"]
    runtime_versions = {
        name: importlib.metadata.version(distribution)
        for name, distribution in {
            "numpy": "numpy", "pandas": "pandas", "scikit_learn": "scikit-learn",
            "joblib": "joblib", "xgboost": "xgboost",
        }.items()
        if (out_dir / "xgboost_multimodal.joblib").exists() or name != "xgboost"
    }
    manifest = {
        "schema_version": 1,
        "model_version": metadata["model_version"],
        "python_minor": ".".join(platform.python_version().split(".")[:2]),
        "runtime_versions": runtime_versions,
        "files": {path.name: {"sha256": sha256_file(path), "bytes": path.stat().st_size} for path in files},
    }
    (out_dir / "artifact_manifest.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    return manifest


def load_verified_dataset_manifest(path: Path, data_path: Path) -> dict[str, Any]:
    manifest = json.loads(path.read_text(encoding="utf-8"))
    if manifest.get("mode") != "SIMULATED_OFFLINE" or not isinstance(manifest.get("files"), list):
        raise ValueError("Dataset manifest must describe SIMULATED_OFFLINE data and file hashes")
    expected_hash = hashlib.sha256(data_path.read_bytes()).hexdigest()
    if not any(isinstance(item, dict) and Path(item.get("path", "")).name == data_path.name and item.get("sha256") == expected_hash for item in manifest["files"]):
        raise ValueError("Dataset manifest hash does not match the training dataset")
    # Store portable file names in model metadata, never a developer-specific absolute path.
    manifest["files"] = [{**item, "path": Path(item["path"]).name} for item in manifest["files"]]
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="datasets/samples/generated/episodes.csv")
    parser.add_argument("--manifest", default="datasets/manifests/simulated_episodes_v1.json")
    parser.add_argument("--out-dir", default="apps/ml-service/artifacts")
    parser.add_argument("--results-md", default="ml/evaluation/RESULTS.md")
    parser.add_argument("--results-json", default="ml/evaluation/results.json")
    parser.add_argument("--random-state", type=int, default=42)
    parser.add_argument("--model-version", default=None, help="Optional explicit version; must match the generated data/model configuration.")
    args = parser.parse_args()
    data_path = Path(args.data)
    dataset_manifest = load_verified_dataset_manifest(Path(args.manifest), data_path)
    try:
        model_version = resolve_model_version(
            generator_seed=dataset_manifest["generator_seed"],
            episodes_per_class=dataset_manifest["episodes_per_class"],
            model_random_state=args.random_state,
            dataset_schema_version=dataset_manifest["schema_version"],
            requested_version=args.model_version,
        )
    except (KeyError, TypeError, ValueError) as exc:
        parser.error(str(exc))
    df = load_dataset(data_path)
    assert_no_leakage(df)
    splits = split_df(df)

    models = build_models(args.random_state)
    model_metas: dict[str, Any] = {}
    for name, model in models.items():
        model_metas[name] = fit_and_eval(name, model, splits)

    anomaly_model, anomaly_meta = train_anomaly(splits, args.random_state)

    selected = select_model(model_metas)
    selected_validation = model_metas[selected]["metrics"]["val"]["macro_f1"]
    logs_validation = model_metas.get("logs_only", {}).get("metrics", {}).get("val", {}).get("macro_f1")
    if selected == "logs_only":
        comparison_note = "Logs-only was best or tied-best on validation; model selection used validation only. Test results are reported separately and were not used to select the default."
    elif logs_validation is not None and selected_validation <= logs_validation + 0.01:
        comparison_note = f"{selected} was only marginally different from logs_only on validation macro F1 ({selected_validation:.4f} vs {logs_validation:.4f}); test results were held out from selection."
    else:
        comparison_note = f"{selected} had the best validation macro F1 ({selected_validation:.4f}); test results are reported separately and were not used to select the default."

    metadata = save_artifacts(Path(args.out_dir), models, model_metas, anomaly_model, anomaly_meta, dataset_manifest, args.random_state, model_version)
    metadata["selected_default_model"] = selected
    metadata["comparison_note"] = comparison_note
    metadata["template_family_overlap_audit"] = audit_template_family_overlap(df)
    (Path(args.out_dir) / "model_metadata.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    write_artifact_manifest(Path(args.out_dir), metadata)
    write_results(Path(args.results_md), Path(args.results_json), metadata, selected, comparison_note)
    print(json.dumps({"ok": True, "selected": selected, "test_metrics": {k: v["metrics"]["test"]["macro_f1"] for k,v in model_metas.items()}}, indent=2))


if __name__ == "__main__":
    main()
