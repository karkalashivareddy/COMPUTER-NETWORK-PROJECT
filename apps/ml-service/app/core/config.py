from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Settings:
    service_name: str = "netsentinel-ml-service"
    api_prefix: str = "/api/v1"
    artifact_dir: Path = Path(os.getenv("ML_ARTIFACT_DIR", Path(__file__).resolve().parents[2] / "artifacts"))
    model_name: str = os.getenv("ML_MODEL_NAME", "logs_only")
    allow_training: bool = os.getenv("ML_ALLOW_TRAINING", "false").lower() == "true"
    max_log_messages: int = int(os.getenv("ML_MAX_LOG_MESSAGES", "200"))
    max_log_chars: int = int(os.getenv("ML_MAX_LOG_CHARS", "8000"))
    max_request_bytes: int = int(os.getenv("ML_MAX_REQUEST_BYTES", "262144"))
    max_concurrent_requests: int = int(os.getenv("ML_MAX_CONCURRENT_REQUESTS", "32"))
    unknown_threshold: float = float(os.getenv("ML_UNKNOWN_THRESHOLD", "0.45"))
    contradiction_margin: float = float(os.getenv("ML_CONTRADICTION_MARGIN", "0.20"))


settings = Settings()
