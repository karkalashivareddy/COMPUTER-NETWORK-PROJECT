import argparse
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
if str(SERVICE_ROOT) not in sys.path:
    sys.path.insert(0, str(SERVICE_ROOT))

from app.models.wrappers import LabelEncodedClassifier  # noqa: E402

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
    return df


def assert_no_leakage(df: pd.DataFrame) -> None:
    bad = FORBIDDEN.intersection(set(NUMERIC_FEATURES + [TEXT_FEATURE]))
    if bad:
        raise ValueError(f"Forbidden features in model feature schema: {sorted(bad)}")


def split_df(df: pd.DataFrame) -> dict[str, pd.DataFrame]:
    out = {s: df[df["split"] == s].copy() for s in ["train", "val", "test"]}
    for s, part in out.items():
        if part.empty:
            raise ValueError(f"Empty split: {s}")
    ids = {s: set(part["episode_id"]) for s, part in out.items()}
    assert ids["train"].isdisjoint(ids["val"])
    assert ids["train"].isdisjoint(ids["test"])
    assert ids["val"].isdisjoint(ids["test"])
    return out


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


def save_artifacts(out_dir: Path, models: dict[str, Any], model_metas: dict[str, Any], anomaly_model: Any, anomaly_meta: dict[str, Any], dataset_manifest: dict[str, Any]) -> dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    joblib.dump(models["logs_only"], out_dir / "logs_only_logreg.joblib")
    joblib.dump(models["random_forest_multimodal"], out_dir / "random_forest_multimodal.joblib")
    if "xgboost_multimodal" in models:
        joblib.dump(models["xgboost_multimodal"], out_dir / "xgboost_multimodal.joblib")
    joblib.dump(anomaly_model, out_dir / "isolation_forest_anomaly.joblib")

    model_version = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + "-sim-v1"
    metadata = {
        "model_version": model_version,
        "trained_at": datetime.now(timezone.utc).isoformat(),
        "dataset_mode": "SIMULATED_OFFLINE",
        "dataset_manifest": dataset_manifest,
        "random_state": 42,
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
    lines.append(f"- Dataset manifest: `{metadata['dataset_manifest']}`")
    lines.append(f"- Random state: `{metadata['random_state']}`")
    lines.append("")
    lines.append("## Leakage / split controls")
    lines.append("")
    lines.append("- Episode-level split: train/val/test assigned per episode; no overlapping episodes.")
    lines.append("- Forbidden model inputs excluded: `fault_class`, `label`, `ground_truth`, `scenario_id`, `episode_id`, `filename`, `file_path`, `split`.")
    lines.append("- Labels used only as training/evaluation targets offline.")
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


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="datasets/samples/generated/episodes.csv")
    parser.add_argument("--manifest", default="datasets/manifests/simulated_episodes_v1.json")
    parser.add_argument("--out-dir", default="apps/ml-service/artifacts")
    parser.add_argument("--results-md", default="ml/evaluation/RESULTS.md")
    parser.add_argument("--results-json", default="ml/evaluation/results.json")
    parser.add_argument("--random-state", type=int, default=42)
    args = parser.parse_args()

    df = load_dataset(Path(args.data))
    assert_no_leakage(df)
    splits = split_df(df)

    models = build_models(args.random_state)
    model_metas: dict[str, Any] = {}
    for name, model in models.items():
        model_metas[name] = fit_and_eval(name, model, splits)

    anomaly_model, anomaly_meta = train_anomaly(splits, args.random_state)

    candidates = []
    for name in ["logs_only", "random_forest_multimodal", "xgboost_multimodal"]:
        if name in model_metas:
            t = model_metas[name]["metrics"]["test"]
            candidates.append((name, t["macro_f1"], t["accuracy"]))
    best = max(candidates, key=lambda x: (x[1], x[2]))
    logs = next((c for c in candidates if c[0] == "logs_only"), None)
    if best[0] == "logs_only":
        comparison_note = "Logs-only baseline was the best or tied-best model on this simulated dataset; no complex model gain was demonstrated."
    else:
        if logs and best[1] <= logs[1] + 0.01:
            comparison_note = f"{best[0]} was only marginally different from logs_only on simulated test macro F1 ({best[1]:.4f} vs {logs[1]:.4f}); treat gain as small/simulated-data-only."
        else:
            comparison_note = f"{best[0]} outperformed logs_only on simulated test macro F1 ({best[1]:.4f} vs {logs[1] if logs else float('nan'):.4f}); this is a simulated-data result only."
    selected = best[0]

    metadata = save_artifacts(Path(args.out_dir), models, model_metas, anomaly_model, anomaly_meta, args.manifest)
    metadata["selected_default_model"] = selected
    metadata["comparison_note"] = comparison_note
    (Path(args.out_dir) / "model_metadata.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    write_results(Path(args.results_md), Path(args.results_json), metadata, selected, comparison_note)
    print(json.dumps({"ok": True, "selected": selected, "test_metrics": {k: v["metrics"]["test"]["macro_f1"] for k,v in model_metas.items()}}, indent=2))


if __name__ == "__main__":
    main()
