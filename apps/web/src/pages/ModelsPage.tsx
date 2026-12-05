import { Cpu, RefreshCw, ShieldAlert } from "lucide-react";

import {
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  ModeBadge,
  Notice,
  PageHeader,
  StatCard,
  StatusBadge,
} from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, titleCase } from "../lib/format";
import { useAsync } from "../lib/useAsync";

interface ModelInfo {
  name: string;
  version: string;
  task: string;
  artifact: string;
  loaded: boolean;
  trained_at: string | null;
  metrics_summary: Record<string, unknown>;
  notes: string[];
}

interface ModelsPayload {
  status: string;
  service?: string;
  models?: { models: ModelInfo[]; default_model: string };
  semantics?: string;
  error?: string;
}

export function ModelsPage() {
  const state = useAsync(() => api.reports.models() as Promise<ModelsPayload>, []);

  if (state.loading && !state.data) return <LoadingState label="Reading model metadata from the ML service…" />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;

  const data = state.data;
  const models = data?.models?.models ?? [];
  const defaultModel = data?.models?.default_model;
  const available = data?.status === "AVAILABLE";

  return (
    <>
      <PageHeader
        title="Model operations"
        description="Model cards, artifact readiness and measured metrics, returned by the Python ML service. Training data is SIMULATED_OFFLINE; no number here is production evidence."
        actions={
          <button className="btn" onClick={state.reload} type="button">
            <RefreshCw size={14} /> Refresh
          </button>
        }
      />

      <div className="grid grid-4">
        <StatCard
          label="Service status"
          value={data?.status ?? "UNAVAILABLE"}
          tone={available ? "accent" : "bad"}
          foot={data?.service ?? "netsentinel-ml-service"}
        />
        <StatCard label="Models registered" value={models.length} foot="From the artifact manifest" tone="blue" />
        <StatCard
          label="Loaded"
          value={models.filter((model) => model.loaded).length}
          foot="Artifacts currently in memory"
          tone="violet"
        />
        <StatCard
          label="Default model"
          value={<span className="small mono">{defaultModel ?? "—"}</span>}
          foot="Selected at training time"
        />
      </div>

      {!available && (
        <Notice tone="bad" title="ML service unavailable">
          {data?.error ?? "No model metadata is fabricated when the service is unreachable."}
        </Notice>
      )}

      {available && (
        <Notice tone="warn" title="Evidence classification">
          All metrics below were measured on a synthetic SIMULATED_OFFLINE dataset. Perfect scores reflect separability of
          the generated data, not field performance. Models are not calibrated; scores are ranking signals, not
          probabilities.
        </Notice>
      )}

      {models.length === 0 ? (
        <Card title="Model cards">
          <EmptyState title="No model metadata available">
            The ML service did not return any model cards. Train artifacts offline before evaluating readiness.
          </EmptyState>
        </Card>
      ) : (
        <div className="grid grid-2">
          {models.map((model) => {
            const metrics = model.metrics_summary ?? {};
            const test = (metrics.test ?? {}) as Record<string, unknown>;
            return (
              <Card
                key={model.name}
                title={
                  <span className="row" style={{ gap: 8 }}>
                    <Cpu size={15} /> {model.name}
                  </span>
                }
                subtitle={titleCase(model.task)}
                actions={
                  <>
                    <StatusBadge status={model.loaded ? "READY" : "OFFLINE"} label={model.loaded ? "Loaded" : "Idle"} />
                    {model.name === defaultModel && <span className="pill status-accent">Default</span>}
                  </>
                }
              >
                <dl className="kv">
                  <dt>Version</dt>
                  <dd className="mono tiny">{model.version}</dd>
                  <dt>Artifact</dt>
                  <dd className="mono tiny">{model.artifact}</dd>
                  <dt>Trained at</dt>
                  <dd className="mono tiny">{formatDateTime(model.trained_at)}</dd>
                  <dt>Calibrated</dt>
                  <dd>
                    <ModeBadge mode={(metrics.calibrated as boolean) ? "LIVE" : "OFFLINE"} label={(metrics.calibrated as boolean) ? "Calibrated" : "Not calibrated"} />
                  </dd>
                </dl>

                {Object.keys(test).length > 0 && (
                  <div style={{ marginTop: 14 }}>
                    <div className="tiny dim" style={{ marginBottom: 6 }}>
                      Test split metrics (SIMULATED_OFFLINE)
                    </div>
                    <div className="grid grid-3" style={{ gap: 8 }}>
                      {["accuracy", "macro_f1", "healthy_false_positive_rate"].map((key) =>
                        typeof test[key] === "number" ? (
                          <div key={key} className="card" style={{ boxShadow: "none", padding: 10 }}>
                            <div className="tiny dim">{titleCase(key)}</div>
                            <div className="mono" style={{ fontSize: 18 }}>
                              {formatNumber(test[key] as number, 3)}
                            </div>
                          </div>
                        ) : null,
                      )}
                    </div>
                    {typeof test.n_samples === "number" && (
                      <div className="tiny dim" style={{ marginTop: 6 }}>
                        {formatNumber(test.n_samples as number)} test samples
                      </div>
                    )}
                  </div>
                )}

                {model.notes.length > 0 && (
                  <ul className="tiny dim" style={{ margin: "12px 0 0", paddingLeft: 18, lineHeight: 1.7 }}>
                    {model.notes.map((note) => (
                      <li key={note}>{note}</li>
                    ))}
                  </ul>
                )}
              </Card>
            );
          })}
        </div>
      )}

      <Card title="Governance" subtitle={data?.semantics ?? "Model metadata is served by the ML service"}>
        <div className="row" style={{ gap: 12 }}>
          <ShieldAlert size={16} className="dim" />
          <span className="small muted" style={{ flex: 1 }}>
            Online training is disabled. Artifacts are produced only by the offline training script under a controlled
            flag. The backend never accepts model updates from the browser.
          </span>
        </div>
      </Card>
    </>
  );
}
