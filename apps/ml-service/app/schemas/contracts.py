from __future__ import annotations

from datetime import datetime, timezone
from typing import Annotated, Any, Literal

from pydantic import BaseModel, ConfigDict, Field, StringConstraints


ShortIdentifier = Annotated[str, StringConstraints(min_length=1, max_length=128)]
BoundedLabel = Annotated[str, StringConstraints(min_length=1, max_length=128)]
LogText = Annotated[str, StringConstraints(max_length=500)]
MetadataKey = Annotated[str, StringConstraints(min_length=1, max_length=64)]
MetadataValue = Annotated[str, StringConstraints(max_length=256)]
FeatureName = Annotated[str, StringConstraints(min_length=1, max_length=64)]


FaultClass = Literal[
    "healthy",
    "link_failure",
    "router_unavailable",
    "packet_loss",
    "high_latency",
    "dns_failure",
    "congestion",
]


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class HealthResponse(StrictModel):
    status: Literal["ok"]
    service: str = "netsentinel-ml-service"
    timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))


class ReadyResponse(StrictModel):
    status: Literal["ready", "not_ready"]
    model_loaded: bool
    model_version: str | None = None
    artifact_path: str | None = None
    timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    reason: str | None = None


class EvaluationValidity(StrictModel):
    status: Literal["invalid", "limited", "unknown"]
    benchmark_usable: bool
    reason: str


class ModelInfo(StrictModel):
    name: str
    version: str
    task: str
    artifact: str
    loaded: bool
    trained_at: str | None = None
    metrics_summary: dict[str, Any] = Field(default_factory=dict)
    evaluation_validity: EvaluationValidity
    notes: list[str] = Field(default_factory=list)


class ModelsResponse(StrictModel):
    models: list[ModelInfo]
    default_model: str


class TopologyContext(StrictModel):
    nodes_total: int | None = Field(default=None, ge=0, le=100_000)
    links_total: int | None = Field(default=None, ge=0, le=500_000)
    affected_nodes: list[BoundedLabel] = Field(default_factory=list, max_length=64)
    affected_links: list[BoundedLabel] = Field(default_factory=list, max_length=64)
    recent_changes: list[LogText] = Field(default_factory=list, max_length=64)


class PredictRequest(StrictModel):
    episode_id: ShortIdentifier | None = None
    features: dict[FeatureName, float | int | bool] = Field(default_factory=dict, max_length=32)
    log_messages: list[LogText] = Field(default_factory=list, max_length=200)
    topology_context: TopologyContext = Field(default_factory=TopologyContext)
    recent_events: list[LogText] = Field(default_factory=list, max_length=200)
    metadata: dict[MetadataKey, MetadataValue] = Field(default_factory=dict, max_length=16)


class EvidenceItem(StrictModel):
    type: Literal["model", "rule", "topology", "contradiction", "anomaly"]
    source: str
    detail: str
    weight: float | None = None


class RankedCandidate(StrictModel):
    fault_class: FaultClass | Literal["unknown"]
    score: float = Field(ge=0.0, le=1.0)
    confidence_semantics: str = "Softmax-like model score normalized after rule fusion; not calibrated probability unless evaluation states calibration."


class FeatureContribution(StrictModel):
    feature: str
    contribution: float
    direction: Literal["toward", "away", "neutral"]
    method: Literal["shap", "tree_importance", "rule", "template"]


class PredictResponse(StrictModel):
    predicted_class: FaultClass | Literal["unknown"]
    ranked_candidates: list[RankedCandidate]
    evidence: list[EvidenceItem]
    feature_contributions: list[FeatureContribution]
    model_version: str
    inference_timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    limitations: list[str]
    unknown: bool = False
    anomaly: dict[str, Any] | None = None


class AnomalyResponse(StrictModel):
    is_anomaly: bool
    anomaly_score: float
    threshold: float
    model_version: str
    inference_timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    evidence: list[EvidenceItem]
    limitations: list[str]


class TrainResponse(StrictModel):
    status: Literal["disabled", "started", "completed"]
    message: str


class ErrorResponse(StrictModel):
    error: dict[str, Any]
