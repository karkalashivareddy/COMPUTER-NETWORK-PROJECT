from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, HTTPException

from app.core.config import settings
from app.core.constants import ARTIFACT_FILES
from app.schemas.contracts import (
    AnomalyResponse,
    ErrorResponse,
    HealthResponse,
    ModelInfo,
    ModelsResponse,
    PredictRequest,
    PredictResponse,
    ReadyResponse,
    TrainResponse,
)
from app.services.inference import LIMITATIONS, predict, score_anomaly
from app.services.model_store import model_store
from app.services.validation import validate_predict_request

router = APIRouter()


def _err(status: int, code: str, message: str, details: dict | None = None) -> HTTPException:
    return HTTPException(status_code=status, detail={"code": code, "message": message, "details": details or {}})


@router.get("/health", response_model=HealthResponse)
def health() -> HealthResponse:
    return HealthResponse(status="ok", timestamp=datetime.now(timezone.utc))


@router.get("/ready", response_model=ReadyResponse)
def ready() -> ReadyResponse:
    try:
        loaded = model_store.ensure_loaded()
        return ReadyResponse(status="ready", model_loaded=True, model_version=str(loaded.metadata.get("model_version")), artifact_path=str(model_store.artifact_dir), timestamp=datetime.now(timezone.utc))
    except Exception as exc:
        return ReadyResponse(status="not_ready", model_loaded=False, artifact_path=str(model_store.artifact_dir), reason=str(exc), timestamp=datetime.now(timezone.utc))


@router.get("/models", response_model=ModelsResponse)
def models() -> ModelsResponse:
    meta = {}
    try:
        meta = model_store.ensure_loaded().metadata
    except Exception:
        meta = {}
    infos: list[ModelInfo] = []
    models_meta = meta.get("models", {})
    for name, filename in ARTIFACT_FILES.items():
        if name == "metadata":
            continue
        m = models_meta.get(name, {})
        # The artifact manifest stores metrics under "metrics". Merge in the
        # model-level calibration flag so clients do not have to guess it.
        summary = dict(m.get("metrics_summary") or m.get("metrics") or {})
        summary["calibrated"] = bool(m.get("calibrated", False))
        infos.append(ModelInfo(
            name=name,
            version=str(meta.get("model_version", "untrained")),
            task=str(m.get("task", "unknown")),
            artifact=filename,
            loaded=model_store.loaded is not None and (name == model_store.loaded.model_name or name == "isolation_forest_anomaly"),
            trained_at=meta.get("trained_at"),
            metrics_summary=summary,
            notes=m.get("notes", []),
        ))
    return ModelsResponse(models=infos, default_model=settings.model_name)


@router.post("/predict", response_model=PredictResponse, responses={422: {"model": ErrorResponse}})
def predict_endpoint(req: PredictRequest) -> PredictResponse:
    try:
        clean = validate_predict_request(req)
        return predict(clean)
    except HTTPException:
        raise
    except FileNotFoundError as exc:
        raise _err(503, "MODEL_NOT_READY", str(exc))
    except Exception as exc:
        raise _err(500, "PREDICTION_FAILED", "Prediction failed", {"error": str(exc)})


@router.post("/anomaly", response_model=AnomalyResponse, responses={422: {"model": ErrorResponse}})
def anomaly_endpoint(req: PredictRequest) -> AnomalyResponse:
    try:
        clean = validate_predict_request(req)
        return score_anomaly(clean)
    except HTTPException:
        raise
    except FileNotFoundError as exc:
        raise _err(503, "MODEL_NOT_READY", str(exc))
    except Exception as exc:
        raise _err(500, "ANOMALY_FAILED", "Anomaly scoring failed", {"error": str(exc)})


@router.post("/explain", response_model=PredictResponse, responses={422: {"model": ErrorResponse}})
def explain_endpoint(req: PredictRequest) -> PredictResponse:
    # Explain returns the same structured prediction with evidence/contributions.
    try:
        clean = validate_predict_request(req)
        result = predict(clean)
        # make limitation explicit
        result.limitations = list(dict.fromkeys(result.limitations + ["Explain endpoint returns model/rule contributions and evidence; it is not a causal proof."]))
        return result
    except HTTPException:
        raise
    except FileNotFoundError as exc:
        raise _err(503, "MODEL_NOT_READY", str(exc))
    except Exception as exc:
        raise _err(500, "EXPLAIN_FAILED", "Explanation failed", {"error": str(exc)})


@router.post("/train", response_model=TrainResponse)
def train_endpoint() -> TrainResponse:
    if not settings.allow_training:
        raise HTTPException(status_code=403, detail={"code": "TRAINING_DISABLED", "message": "Training is disabled. Run offline training script (ml/training/train_models.py) with ML_ALLOW_TRAINING=true only in controlled dev environments."})
    # Guarded: do not run arbitrary training in API process by default.
    return TrainResponse(status="disabled", message="Online training endpoint is intentionally restricted. Use offline script: python ml/training/train_models.py")
