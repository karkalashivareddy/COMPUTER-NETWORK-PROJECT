from __future__ import annotations

import math
import re
from typing import Any

from fastapi import HTTPException

from app.core.config import settings
from app.core.constants import FORBIDDEN_FEATURES, NUMERIC_FEATURES
from app.schemas.contracts import PredictRequest


_WHITESPACE = re.compile(r"\s+")
_INTEGER_FEATURES = {"link_down_count", "neighbor_loss_count", "route_change_count", "timeout_count"}
_FEATURE_RANGES: dict[str, tuple[float, float]] = {
    "link_down_count": (0, 1_000_000),
    "neighbor_loss_count": (0, 1_000_000),
    "packet_loss_pct": (0, 100),
    "latency_ms_p95": (0, 1_000_000),
    "jitter_ms": (0, 1_000_000),
    "queue_depth_pct": (0, 100),
    "dns_failure_rate": (0, 1),
    "retransmit_rate": (0, 1),
    "interface_error_rate": (0, 1),
    "route_change_count": (0, 1_000_000),
    "timeout_count": (0, 1_000_000),
    "availability_pct": (0, 100),
}


def sanitize_log_messages(messages: list[str]) -> list[str]:
    cleaned: list[str] = []
    remaining = max(0, settings.max_log_chars)
    for msg in messages[: max(0, settings.max_log_messages)]:
        text = _WHITESPACE.sub(" ", msg).strip()
        if not text or remaining == 0:
            continue
        bounded = text[: min(500, remaining)]
        cleaned.append(bounded)
        remaining -= len(bounded)
    return cleaned


def validate_predict_request(req: PredictRequest) -> PredictRequest:
    forbidden = FORBIDDEN_FEATURES.intersection(req.features.keys())
    if forbidden:
        raise HTTPException(
            status_code=422,
            detail={
                "code": "FORBIDDEN_FEATURES",
                "message": f"Features contain forbidden/leakage fields: {sorted(forbidden)}",
            },
        )

    unknown_features = set(req.features).difference(NUMERIC_FEATURES).difference(FORBIDDEN_FEATURES)
    if unknown_features:
        raise HTTPException(status_code=422, detail={"code": "UNKNOWN_FEATURES", "message": "Features contain unsupported fields", "fields": sorted(unknown_features)})

    # Enforce units and generous physical/application bounds before feature vectorization.
    clean_features: dict[str, float | int | bool] = {}
    for k, v in req.features.items():
        if not isinstance(k, str) or not k:
            raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_NAME", "message": "Feature names must be non-empty strings"})
        if isinstance(v, bool):
            raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_TYPE", "message": f"Feature {k} must be numeric, not boolean"})
        elif isinstance(v, (int, float)):
            try:
                numeric = float(v)
            except OverflowError:
                raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_VALUE", "message": f"Feature {k} must be finite"}) from None
            if not math.isfinite(numeric):
                raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_VALUE", "message": f"Feature {k} must be finite"})
            if k in _INTEGER_FEATURES and not numeric.is_integer():
                raise HTTPException(status_code=422, detail={"code": "FEATURE_MUST_BE_INTEGER", "message": f"Feature {k} must be an integer count"})
            if k in _FEATURE_RANGES:
                lower, upper = _FEATURE_RANGES[k]
                if not lower <= numeric <= upper:
                    raise HTTPException(status_code=422, detail={"code": "FEATURE_OUT_OF_RANGE", "message": f"Feature {k} is outside its accepted range"})
            clean_features[k] = numeric
        else:
            raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_TYPE", "message": f"Feature {k} must be numeric/bool"})

    # keep only known numeric features plus any extra numeric features (allowed but not used by model unless present)
    # but ensure no unknown non-numeric nonsense was injected.
    cleaned = req.model_copy(update={
        "features": clean_features,
        "log_messages": sanitize_log_messages(req.log_messages),
        "recent_events": sanitize_log_messages(req.recent_events),
    })
    if not cleaned.features and not cleaned.log_messages and not cleaned.recent_events:
        raise HTTPException(status_code=422, detail={"code": "EMPTY_INPUT", "message": "Provide features, log_messages, or recent_events"})
    return cleaned


def vectorize_features(features: dict[str, Any]) -> dict[str, float]:
    return {name: float(features.get(name, 0.0) or 0.0) for name in NUMERIC_FEATURES}
