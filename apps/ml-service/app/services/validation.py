from __future__ import annotations

import re
from typing import Any

from fastapi import HTTPException

from app.core.config import settings
from app.core.constants import FORBIDDEN_FEATURES, NUMERIC_FEATURES
from app.schemas.contracts import PredictRequest


_WHITESPACE = re.compile(r"\s+")


def sanitize_log_messages(messages: list[str]) -> list[str]:
    cleaned: list[str] = []
    for msg in messages[: settings.max_log_messages]:
        text = _WHITESPACE.sub(" ", str(msg)).strip()
        if not text:
            continue
        cleaned.append(text[:500])
        if sum(len(x) for x in cleaned) > settings.max_log_chars:
            break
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

    # coerce/validate numeric features are finite-ish numbers; missing handled later.
    clean_features: dict[str, float | int | bool] = {}
    for k, v in req.features.items():
        if not isinstance(k, str) or not k:
            raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_NAME", "message": "Feature names must be non-empty strings"})
        if isinstance(v, bool):
            clean_features[k] = int(v)
        elif isinstance(v, (int, float)):
            if v != v or v in (float("inf"), float("-inf")):
                raise HTTPException(status_code=422, detail={"code": "INVALID_FEATURE_VALUE", "message": f"Feature {k} must be finite"})
            clean_features[k] = float(v)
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
