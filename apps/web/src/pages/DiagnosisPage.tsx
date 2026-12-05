import { FlaskConical, RefreshCw, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { ContributionBars } from "../components/charts";
import {
  Card,
  EmptyState,
  Field,
  ModeBadge,
  Notice,
  PageHeader,
  SeverityBadge,
  StatusBadge,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, titleCase } from "../lib/format";
import { useAsync } from "../lib/useAsync";
import type { DiagnosisResponse } from "../lib/types";

export function DiagnosisPage() {
  const { hasRole } = useAuth();
  const [params] = useSearchParams();
  const [deviceId, setDeviceId] = useState(params.get("deviceId") ?? "");
  const [windowMinutes, setWindowMinutes] = useState(30);
  const [createIncident, setCreateIncident] = useState(true);
  const [title, setTitle] = useState("");
  const [result, setResult] = useState<DiagnosisResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const devices = useAsync(() => api.devices.options(), []);
  const modelStatus = useAsync(() => api.diagnoses.modelStatus(), []);

  async function run() {
    setBusy(true);
    setError(null);
    try {
      const response = await api.diagnoses.run({
        deviceId: deviceId || undefined,
        windowMinutes,
        createIncident,
        title: title || undefined,
      });
      setResult(response);
      modelStatus.reload();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  if (!hasRole("ADMIN", "OPERATOR", "ANALYST")) {
    return (
      <Card title="Diagnosis requires an analyst role">
        <Notice tone="warn">
          Your role can read stored diagnoses through incidents but cannot execute a new diagnosis. This restriction is
          enforced by the backend, not hidden by the UI.
        </Notice>
      </Card>
    );
  }

  const ml = result?.ml;
  const supporting = result?.evidence ?? [];
  const contradicting = result?.contradictingEvidence ?? [];
  const contributions = Object.entries(result?.featureContributions ?? {})
    .map(([feature, value]) => ({ feature, value }))
    .sort((a, b) => Math.abs(b.value) - Math.abs(a.value))
    .slice(0, 14);

  return (
    <>
      <PageHeader
        title="Diagnosis"
        description="Hybrid deterministic rules, topology context and optional ML inference. The confidence score is a fusion score, not a calibrated probability. If the ML service is unavailable the diagnosis is marked DEGRADED and runs rule-only."
        actions={
          <button className="btn" onClick={modelStatus.reload} type="button">
            <RefreshCw size={14} /> Refresh model status
          </button>
        }
      />

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1fr) minmax(0, 1.25fr)" }}>
        <Card title="Run diagnosis" subtitle="Scoped to one device and a bounded time window">
          <div className="stack">
            <Field label="Device (optional)">
              <select className="select" value={deviceId} onChange={(event) => setDeviceId(event.target.value)}>
                <option value="">All devices in window</option>
                {(devices.data ?? []).map((device) => (
                  <option key={device.id} value={device.id}>
                    {device.name}
                  </option>
                ))}
              </select>
            </Field>
            <div className="grid grid-2">
              <Field label="Window (minutes)">
                <input
                  className="input"
                  type="number"
                  min={1}
                  max={1440}
                  value={windowMinutes}
                  onChange={(event) => setWindowMinutes(Number(event.target.value))}
                />
              </Field>
              <Field label="Incident title (optional)">
                <input
                  className="input"
                  value={title}
                  onChange={(event) => setTitle(event.target.value)}
                  placeholder="Auto-generated if empty"
                  maxLength={200}
                />
              </Field>
            </div>
            <label className="checkbox">
              <input
                type="checkbox"
                checked={createIncident}
                onChange={(event) => setCreateIncident(event.target.checked)}
              />
              Create or update an incident with this diagnosis
            </label>
            <button className="btn primary" onClick={() => void run()} disabled={busy} type="button">
              {busy ? <span className="spinner" /> : <FlaskConical size={15} />} Run diagnosis
            </button>
            {error && <div className="notice bad">{error}</div>}
            <div className="notice info">
              A diagnosis reads ClickHouse events and measurements, Neo4j topology, and calls the ML service only if
              it is ready. Missing evidence produces UNKNOWN or DEGRADED, never a fabricated healthy verdict.
            </div>
          </div>
        </Card>

        <Card
          title="ML readiness"
          subtitle="Reported by the ML service /ready endpoint"
          actions={modelStatus.data && <StatusBadge status={Boolean(modelStatus.data.mlReady) ? "READY" : "UNAVAILABLE"} />}
        >
          {modelStatus.loading ? (
            <div className="skeleton" style={{ height: 60 }} />
          ) : modelStatus.error ? (
            <Notice tone="bad">Model status unavailable: {modelStatus.error.message}</Notice>
          ) : (
            <pre className="code" style={{ maxHeight: 260 }}>
              {JSON.stringify(modelStatus.data, null, 2)}
            </pre>
          )}
        </Card>
      </div>

      {result ? (
        <>
          <div className="grid grid-4">
            <div className="stat">
              <div className="stat-label">Predicted class</div>
              <div className="stat-value" style={{ fontSize: 20 }}>
                {titleCase(result.predictedClass)}
              </div>
              <div className="stat-foot">{result.classDescription}</div>
            </div>
            <div className="stat blue">
              <div className="stat-label">Confidence score</div>
              <div className="stat-value">{formatNumber(result.confidence, 3)}</div>
              <div className="stat-foot">{result.confidenceSemantics}</div>
            </div>
            <div className="stat violet">
              <div className="stat-label">Evidence</div>
              <div className="stat-value">{supporting.length}</div>
              <div className="stat-foot">{contradicting.length} contradicting observations</div>
            </div>
            <div className={`stat ${result.unknown ? "warn" : ""}`}>
              <div className="stat-label">Mode / ML</div>
              <div className="stat-value" style={{ fontSize: 18 }}>
                <ModeBadge mode={result.mode} />
              </div>
              <div className="stat-foot">
                {ml?.available ? `Model ${ml.modelVersion}` : "Rule-only (ML unavailable)"}
              </div>
            </div>
          </div>

          {result.unknown && (
            <Notice tone="warn" title="Result is UNKNOWN">
              The evidence was insufficient to assign a supported fault class. This is not a healthy verdict.
            </Notice>
          )}
          {!ml?.available && (
            <Notice tone="warn" title="Diagnosis ran without ML">
              {ml?.error ?? "The ML service was unavailable."} The result is a deterministic rule-only classification and
              is labelled DEGRADED.
            </Notice>
          )}

          <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.3fr) minmax(0, 1fr)" }}>
            <Card
              title="Explanation"
              subtitle={`Model ${result.modelVersion || "—"} · fusion ${result.fusionMethod}`}
              actions={
                result.incidentId ? (
                  <Link className="btn small" to={`/incidents/${result.incidentId}`}>
                    Open incident
                  </Link>
                ) : undefined
              }
            >
              <p className="small muted" style={{ lineHeight: 1.7 }}>{result.explanation}</p>
              {result.rootCauseCandidates.length > 0 && (
                <div style={{ marginTop: 16 }}>
                  <div className="tiny dim" style={{ marginBottom: 8 }}>Root-cause candidates (graph-derived ranking)</div>
                  <div className="stack" style={{ gap: 8 }}>
                    {result.rootCauseCandidates.map((candidate) => (
                      <div key={`${candidate.deviceId}-${candidate.rank}`} className="row between">
                        <div>
                          <span className="small strong">{candidate.deviceName || candidate.deviceId || "unknown"}</span>
                          <div className="tiny dim">{candidate.rationale}</div>
                        </div>
                        <span className="mono small">{formatNumber(candidate.score, 3)}</span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
              {result.limitations.length > 0 && (
                <div className="notice info" style={{ marginTop: 16 }}>
                  <div>
                    <strong style={{ display: "block", marginBottom: 4 }}>Limitations</strong>
                    <ul style={{ margin: 0, paddingLeft: 18 }}>
                      {result.limitations.map((limitation) => (
                        <li key={limitation}>{limitation}</li>
                      ))}
                    </ul>
                  </div>
                </div>
              )}
            </Card>

            <Card title="Feature contributions" subtitle="Signed contribution to the fused decision">
              <ContributionBars data={contributions} />
            </Card>
          </div>

          <Card title="Evidence" subtitle="Every row is a stored observation; supporting and contradicting items are separated" tight>
            {supporting.length + contradicting.length === 0 ? (
              <EmptyState title="No evidence rows" />
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Observed</th>
                      <th>Kind</th>
                      <th>Assessment</th>
                      <th>Summary</th>
                      <th>Source</th>
                      <th>Severity</th>
                      <th>Mode</th>
                    </tr>
                  </thead>
                  <tbody>
                    {[...supporting, ...contradicting].map((row) => (
                      <tr key={`${row.id}-${row.supports}`}>
                        <td className="mono tiny">{formatDateTime(row.observedAt)}</td>
                        <td className="mono tiny">{row.kind}</td>
                        <td>
                          <StatusBadge
                            status={row.supports ? "PASS" : "FAIL"}
                            label={row.supports ? "Supports" : "Contradicts"}
                          />
                        </td>
                        <td className="small">{row.summary}</td>
                        <td className="mono tiny">{row.source}</td>
                        <td>
                          <SeverityBadge severity={row.freshness} />
                        </td>
                        <td>
                          <ModeBadge mode={row.mode} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          <div className="grid grid-2">
            <Card title="Numeric features" subtitle="Computed from the bounded evidence window">
              {Object.keys(result.features ?? {}).length === 0 ? (
                <EmptyState title="No features computed" />
              ) : (
                <div className="table-wrap">
                  <table className="table">
                    <thead>
                      <tr>
                        <th>Feature</th>
                        <th className="num">Value</th>
                        <th className="num">Contribution</th>
                      </tr>
                    </thead>
                    <tbody>
                      {Object.entries(result.features).map(([feature, value]) => (
                        <tr key={feature}>
                          <td className="mono tiny">{feature}</td>
                          <td className="num mono tiny">{formatNumber(value, 4)}</td>
                          <td className="num mono tiny">{formatNumber(result.featureContributions[feature] ?? 0, 4)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Card>
            <Card title="Diagnosis provenance" subtitle="Stored response fields">
              <dl className="kv">
                <dt>Diagnosis ID</dt>
                <dd className="mono tiny">{result.id}</dd>
                <dt>Created</dt>
                <dd className="mono tiny">{formatDateTime(result.createdAt)}</dd>
                <dt>Topology source</dt>
                <dd className="mono tiny">{result.topologySource}</dd>
                <dt>Affected devices</dt>
                <dd className="tiny">{result.affectedDevices.join(", ") || "—"}</dd>
                <dt>Affected services</dt>
                <dd className="tiny">{result.affectedServices.join(", ") || "—"}</dd>
                <dt>ML available</dt>
                <dd>
                  <StatusBadge status={ml?.available ? "READY" : "UNAVAILABLE"} />
                </dd>
                <dt>Incident</dt>
                <dd className="mono tiny">{result.incidentId || "not created"}</dd>
              </dl>
            </Card>
          </div>
        </>
      ) : (
        <Card title="No diagnosis in this session">
          <div className="empty">
            <TriangleAlert size={22} style={{ color: "var(--text-dim)", marginBottom: 8 }} />
            <strong>Run a diagnosis to see evidence-grounded results</strong>
            Results are only rendered from the backend response; nothing is computed in the browser.
          </div>
        </Card>
      )}
    </>
  );
}
