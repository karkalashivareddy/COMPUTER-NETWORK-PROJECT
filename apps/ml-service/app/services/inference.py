from __future__ import annotations

from datetime import datetime, timezone
from typing import Any

import numpy as np
import pandas as pd

from app.core.config import settings
from app.core.constants import FAULT_CLASSES, NUMERIC_FEATURES
from app.schemas.contracts import (
    AnomalyResponse,
    EvidenceItem,
    FeatureContribution,
    PredictRequest,
    PredictResponse,
    RankedCandidate,
)
from app.services.model_store import model_store
from app.services.rules import apply_rules
from app.services.validation import vectorize_features


LIMITATIONS = [
    "Trained on SIMULATED_OFFLINE episode-level telemetry; not validated on real production network captures.",
    "Scores are model/rule fusion scores, not calibrated probabilities unless calibration is explicitly measured in evaluation artifacts.",
    "Class boundary ambiguity exists (e.g., packet_loss vs congestion vs high_latency); unknown is returned when evidence is weak or contradictory.",
    "Feature schema is limited to the generated telemetry/log template and may miss real-world failure modes.",
]


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _normalize(scores: dict[str, float]) -> dict[str, float]:
    total = sum(max(0.0, v) for v in scores.values())
    if total <= 0:
        n = len(scores)
        return {k: 1.0 / n for k in scores}
    return {k: max(0.0, v) / total for k, v in scores.items()}


def _model_input(req: PredictRequest) -> pd.DataFrame:
    row = vectorize_features(req.features)
    log_text = " ".join(req.log_messages + req.recent_events).strip()
    row["log_text"] = log_text
    # include any extra numeric features as stable columns? keep schema fixed for deployed model.
    return pd.DataFrame([row], columns=NUMERIC_FEATURES + ["log_text"])


def _extract_model_scores(model: Any, X: pd.DataFrame) -> tuple[dict[str, float], list[FeatureContribution], list[str]]:
    contributions: list[FeatureContribution] = []
    notes: list[str] = []
    classes = list(getattr(model, "classes_", FAULT_CLASSES))
    if hasattr(model, "predict_proba"):
        proba = model.predict_proba(X)[0]
        scores = {str(cls): float(p) for cls, p in zip(classes, proba)}
    else:
        pred = str(model.predict(X)[0])
        scores = {str(cls): (1.0 if str(cls) == pred else 0.0) for cls in classes}

    # SHAP or fallback importances
    try:
        import shap  # type: ignore

        # try to explain final estimator / tree model
        estimator = model
        if hasattr(model, "named_steps"):
            # For pipelines, explain the classifier on transformed features is complex; fallback below.
            raise RuntimeError("pipeline-shap-fallback")
        explainer = shap.TreeExplainer(estimator)
        shap_vals = explainer.shap_values(X[NUMERIC_FEATURES])
        if isinstance(shap_vals, list):
            # multiclass: use predicted class
            pred_idx = int(np.argmax([scores.get(c, 0.0) for c in classes]))
            vals = np.array(shap_vals[pred_idx])[0]
        else:
            vals = np.array(shap_vals)[0]
        for name, val in sorted(zip(NUMERIC_FEATURES, vals), key=lambda x: abs(float(x[1])), reverse=True)[:8]:
            direction = "toward" if float(val) > 0 else "away" if float(val) < 0 else "neutral"
            contributions.append(FeatureContribution(feature=name, contribution=float(val), direction=direction, method="shap"))
        notes.append("SHAP contributions computed for numeric tree model.")
    except Exception:
        # fallback
        estimator = model
        if hasattr(model, "named_steps") and "clf" in model.named_steps:
            clf = model.named_steps["clf"]
            if hasattr(clf, "feature_importances_"):
                importances = list(getattr(clf, "feature_importances_", []))
                # multimodal pipeline has numeric + text; only expose numeric prefix safely
                for name, val in list(zip(NUMERIC_FEATURES, importances[: len(NUMERIC_FEATURES)]))[:8]:
                    contributions.append(FeatureContribution(feature=name, contribution=float(val), direction="toward", method="tree_importance"))
                notes.append("Used tree feature_importances_ fallback (not SHAP).")
            elif hasattr(clf, "coef_"):
                # logs-only/logreg: expose top template tokens as pseudo-contributions unavailable per-instance safely
                contributions.append(FeatureContribution(feature="log_text", contribution=1.0, direction="toward", method="template"))
                notes.append("Logistic regression coefficients exist; per-instance token SHAP not computed, using template-level fallback.")
        elif hasattr(estimator, "feature_importances_"):
            importances = list(getattr(estimator, "feature_importances_", []))
            for name, val in sorted(zip(NUMERIC_FEATURES, importances), key=lambda x: abs(float(x[1])), reverse=True)[:8]:
                contributions.append(FeatureContribution(feature=name, contribution=float(val), direction="toward", method="tree_importance"))
            notes.append("Used tree feature_importances_ fallback (not SHAP).")
        else:
            notes.append("No per-feature contribution method available; returning empty contributions.")

    return scores, contributions, notes


def predict(req: PredictRequest) -> PredictResponse:
    loaded = model_store.ensure_loaded()
    X = _model_input(req)
    model_scores, contributions, notes = _extract_model_scores(loaded.model, X)
    features = vectorize_features(req.features)
    log_text = " ".join(req.log_messages + req.recent_events)
    rules = apply_rules(features, log_text, req.recent_events, req.topology_context)

    # Hybrid fusion: model 0.65 + rules 0.35 (documented). Rules only add evidence; they don't create labels outside known classes.
    model_norm = _normalize({k: model_scores.get(k, 0.0) for k in FAULT_CLASSES})
    rule_norm = _normalize({k: rules.scores.get(k, 0.0) for k in FAULT_CLASSES})
    fused = {k: 0.65 * model_norm.get(k, 0.0) + 0.35 * rule_norm.get(k, 0.0) for k in FAULT_CLASSES}
    fused_norm = _normalize(fused)
    ranked = sorted(fused_norm.items(), key=lambda kv: kv[1], reverse=True)
    top_class, top_score = ranked[0]
    second_score = ranked[1][1] if len(ranked) > 1 else 0.0
    margin = top_score - second_score

    unknown = False
    unknown_reasons: list[str] = []
    if top_score < settings.unknown_threshold:
        unknown = True
        unknown_reasons.append(f"Top fused score {top_score:.3f} below unknown threshold {settings.unknown_threshold:.2f}.")
    if margin < 0.10 and top_score < 0.60:
        unknown = True
        unknown_reasons.append(f"Top-two margin {margin:.3f} is ambiguous.")
    # contradiction-driven unknown
    if rules.contradictions and margin < settings.contradiction_margin:
        unknown = True
        unknown_reasons.append("Rule/model evidence is contradictory and margin is small.")

    predicted = "unknown" if unknown else top_class
    evidence = [EvidenceItem(type="model", source=loaded.model_name, detail=f"Model top classes: {', '.join([f'{k}={model_norm[k]:.3f}' for k,_ in ranked[:3]])}", weight=0.65)]
    evidence.extend(rules.evidence)
    for reason in unknown_reasons:
        evidence.append(EvidenceItem(type="contradiction" if "contradict" in reason.lower() else "rule", source="fusion", detail=reason))

    anomaly = None
    if loaded.anomaly_model is not None:
        anomaly = score_anomaly(req)

    ranked_candidates = [RankedCandidate(fault_class=("unknown" if unknown and k == top_class else k), score=float(v)) for k, v in ranked]
    if unknown:
        # ensure unknown is first
        ranked_candidates = [RankedCandidate(fault_class="unknown", score=float(top_score))] + [c for c in ranked_candidates if c.fault_class != "unknown"]

    limitations = list(LIMITATIONS)
    limitations.extend(notes)
    if loaded.metadata.get("models", {}).get(loaded.model_name, {}).get("metrics", {}).get("calibrated") is False:
        limitations.append("Model probabilities were not post-hoc calibrated; scores are raw/fused model outputs.")

    return PredictResponse(
        predicted_class=predicted,
        ranked_candidates=ranked_candidates,
        evidence=evidence,
        feature_contributions=contributions,
        model_version=str(loaded.metadata.get("model_version", "unknown")),
        inference_timestamp=_utcnow(),
        limitations=limitations,
        unknown=unknown,
        anomaly=anomaly.model_dump() if anomaly else None,
    )


def score_anomaly(req: PredictRequest) -> AnomalyResponse:
    loaded = model_store.ensure_loaded()
    if loaded.anomaly_model is None:
        raise ValueError("Anomaly model not loaded")
    X = _model_input(req)[NUMERIC_FEATURES]
    # IsolationForest: lower decision_function => more anomalous. invert for intuitive score.
    raw = float(loaded.anomaly_model.decision_function(X)[0])
    score = float(-raw)
    threshold = float((loaded.anomaly_metadata or {}).get("threshold", 0.0))
    is_anomaly = score >= threshold
    evidence = [EvidenceItem(type="anomaly", source="isolation_forest", detail=f"Anomaly score={score:.4f}, threshold={threshold:.4f} (higher means more anomalous).", weight=abs(score))]
    limitations = [
        "Anomaly detection is unsupervised and trained on simulated healthy-ish/varied baseline episodes; it flags unusual telemetry, not root cause.",
        "Threshold is derived from training score quantile and may not generalize to real networks.",
    ]
    return AnomalyResponse(
        is_anomaly=is_anomaly,
        anomaly_score=score,
        threshold=threshold,
        model_version=str(loaded.metadata.get("model_version", "unknown")),
        inference_timestamp=_utcnow(),
        evidence=evidence,
        limitations=limitations,
    )
