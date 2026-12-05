import { ArrowLeft, FlaskConical, RefreshCw, Send } from "lucide-react";
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import {
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  ModeBadge,
  Notice,
  SeverityBadge,
  StatusBadge,
  Tabs,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, relativeTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";

const NEXT: Record<string, string[]> = {
  DETECTED: ["CORRELATED", "ACKNOWLEDGED"],
  CORRELATED: ["DIAGNOSED", "ACKNOWLEDGED", "INVESTIGATING"],
  DIAGNOSED: ["ACKNOWLEDGED", "INVESTIGATING", "MITIGATED"],
  ACKNOWLEDGED: ["INVESTIGATING", "MITIGATED"],
  INVESTIGATING: ["MITIGATED"],
  MITIGATED: ["VERIFIED", "INVESTIGATING", "RESOLVED"],
  VERIFIED: ["RESOLVED", "INVESTIGATING"],
  RESOLVED: ["INVESTIGATING"],
};

type Tab = "evidence" | "timeline" | "notes" | "recovery";

export function IncidentDetailPage() {
  const { id = "" } = useParams();
  const { hasRole } = useAuth();
  const detail = useAsync(() => api.incidents.detail(id), [id]);
  const [tab, setTab] = useState<Tab>("evidence");
  const [nextStatus, setNextStatus] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [newNote, setNewNote] = useState("");

  if (detail.loading && !detail.data) return <LoadingState label="Loading incident evidence…" />;
  if (detail.error) {
    return (
      <div className="stack">
        <Link to="/incidents" className="back-link">
          <ArrowLeft size={13} /> Back to incidents
        </Link>
        <ErrorState error={detail.error} onRetry={detail.reload} />
      </div>
    );
  }
  if (!detail.data) return null;

  const { incident, diagnosis, evidence, notes, recoveries, timeline, warnings } = detail.data;
  const diagnosisView = diagnosis && "predictedClass" in diagnosis ? diagnosis : null;
  const allowed = NEXT[incident.status] ?? [];

  async function transition() {
    if (!nextStatus) {
      setActionError("Choose the next status.");
      return;
    }
    setBusy(true);
    setActionError(null);
    try {
      await api.incidents.transition(id, {
        expectedVersion: incident.version,
        nextStatus,
        note: note || undefined,
      });
      setNextStatus("");
      setNote("");
      detail.reload();
    } catch (cause) {
      setActionError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  async function addNote() {
    if (!newNote.trim()) return;
    setBusy(true);
    setActionError(null);
    try {
      await api.incidents.addNote(id, newNote.trim());
      setNewNote("");
      detail.reload();
    } catch (cause) {
      setActionError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div>
        <Link to="/incidents" className="back-link">
          <ArrowLeft size={13} /> Back to incidents
        </Link>
        <div className="detail-head">
          <div style={{ flex: 1, minWidth: 280 }}>
            <h2>{incident.title}</h2>
            <div className="row" style={{ gap: 7, marginTop: 8 }}>
              <StatusBadge status={incident.status} />
              <SeverityBadge severity={incident.severity} />
              <ModeBadge mode={incident.mode} />
              <span className="pill mono">{incident.faultClass}</span>
              <span className="pill mono">v{incident.version}</span>
            </div>
            <p className="tiny dim" style={{ marginTop: 8 }}>
              {incident.id} · owner {incident.owner || "unassigned"} · detected {formatDateTime(incident.detectedAt)} ·{" "}
              confidence {formatNumber(incident.confidence, 3)}
            </p>
          </div>
          <div className="row">
            <Link className="btn" to={`/diagnosis?deviceId=${encodeURIComponent(incident.affectedDevices[0] ?? "")}`}>
              <FlaskConical size={14} /> Run diagnosis
            </Link>
            <button className="btn" onClick={detail.reload} type="button">
              <RefreshCw size={14} /> Reload
            </button>
          </div>
        </div>
      </div>

      {warnings.map((warning) => (
        <Notice key={warning} tone="warn">
          {warning}
        </Notice>
      ))}

      {incident.summary && (
        <Card title="Summary" subtitle="Stored incident narrative">
          <p className="small muted" style={{ lineHeight: 1.65 }}>
            {incident.summary}
          </p>
          {incident.affectedDevices.length > 0 && (
            <div className="row" style={{ gap: 6, marginTop: 12 }}>
              <span className="tiny dim">Affected devices:</span>
              {incident.affectedDevices.map((device) => (
                <Link key={device} className="pill mono" to={`/devices/${device}`}>
                  {device}
                </Link>
              ))}
            </div>
          )}
        </Card>
      )}

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.45fr) minmax(0, 1fr)" }}>
        <Card title="Diagnosis" subtitle="Latest stored explainable diagnosis attached to this incident">
          {!diagnosisView ? (
            <EmptyState title="No stored diagnosis">
              Run a diagnosis to populate an explainable classification and evidence links.
            </EmptyState>
          ) : (
            <div className="stack">
              <div className="row between" style={{ flexWrap: "wrap" }}>
                <div>
                  <div className="row" style={{ gap: 7 }}>
                    <span className="pill status-accent mono">{diagnosisView.predictedClass}</span>
                    <ModeBadge mode={diagnosisView.mode} />
                    {diagnosisView.unknown && <span className="pill mode-offline">Unknown</span>}
                  </div>
                  <div className="tiny dim" style={{ marginTop: 5 }}>
                    Model {diagnosisView.modelVersion || "—"} · fusion {diagnosisView.fusionMethod || "—"}
                  </div>
                </div>
                <div style={{ textAlign: "right" }}>
                  <div className="mono" style={{ fontSize: 24 }}>{formatNumber(diagnosisView.confidence, 3)}</div>
                  <div className="tiny dim">{diagnosisView.confidenceSemantics}</div>
                </div>
              </div>
              <p className="small muted" style={{ lineHeight: 1.6 }}>
                {diagnosisView.explanation}
              </p>
              {diagnosisView.rootCauseCandidates.length > 0 && (
                <div>
                  <div className="tiny dim" style={{ marginBottom: 6 }}>Root-cause candidates</div>
                  <div className="stack" style={{ gap: 6 }}>
                    {diagnosisView.rootCauseCandidates.map((candidate) => (
                      <div key={candidate.id} className="row between">
                        <div>
                          <span className="small strong">{candidate.deviceName || candidate.deviceId}</span>
                          <div className="tiny dim">{candidate.rationale}</div>
                        </div>
                        <span className="mono small">{formatNumber(candidate.score, 3)}</span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}
        </Card>

        <Card title="Lifecycle" subtitle="Server-enforced transitions with optimistic versioning">
          {hasRole("ADMIN", "OPERATOR") ? (
            <div className="stack">
              <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
                {allowed.length === 0 ? (
                  <span className="tiny dim">No further transitions from {incident.status}.</span>
                ) : (
                  allowed.map((status) => (
                    <button
                      key={status}
                      className={`btn small ${nextStatus === status ? "primary" : ""}`}
                      onClick={() => setNextStatus(status)}
                      type="button"
                    >
                      {status}
                    </button>
                  ))
                )}
              </div>
              {nextStatus && (
                <>
                  <div className="field">
                    <label>Transition note (optional)</label>
                    <textarea
                      className="textarea"
                      value={note}
                      onChange={(event) => setNote(event.target.value)}
                      maxLength={2000}
                      placeholder={`Why move to ${nextStatus}?`}
                    />
                  </div>
                  <button className="btn primary" onClick={() => void transition()} disabled={busy} type="button">
                    {busy ? <span className="spinner" /> : <Send size={14} />} Apply transition to {nextStatus}
                  </button>
                </>
              )}
              <div className="tiny dim">
                Expected version {incident.version}. If another operator changes the incident first, the server rejects
                this update with a conflict instead of overwriting.
              </div>
            </div>
          ) : (
            <Notice tone="info">Your role can read this incident but cannot change its lifecycle.</Notice>
          )}
          {actionError && <div className="notice bad" style={{ marginTop: 10 }}>{actionError}</div>}
          <hr className="divider" style={{ margin: "16px 0" }} />
          <dl className="kv">
            <dt>Created</dt>
            <dd className="mono tiny">{formatDateTime(incident.createdAt)}</dd>
            <dt>Updated</dt>
            <dd className="mono tiny">{formatDateTime(incident.updatedAt)}</dd>
            <dt>Resolved</dt>
            <dd className="mono tiny">{formatDateTime(incident.resolvedAt)}</dd>
            <dt>Source</dt>
            <dd className="mono tiny">{incident.source}</dd>
          </dl>
        </Card>
      </div>

      <div className="row between">
        <Tabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { id: "evidence", label: `Evidence (${evidence.length})` },
            { id: "timeline", label: `Timeline (${timeline.length})` },
            { id: "notes", label: `Notes (${notes.length})` },
            { id: "recovery", label: `Recovery (${recoveries.length})` },
          ]}
        />
      </div>

      {tab === "evidence" && (
        <Card title="Evidence references" subtitle="Supporting and contradicting observations persisted with the diagnosis" tight>
          {evidence.length === 0 ? (
            <EmptyState title="No evidence attached">
              Evidence is created by diagnosis. Nothing is invented to fill this table.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Observed</th>
                    <th>Kind</th>
                    <th>Supports</th>
                    <th>Summary</th>
                    <th>Source</th>
                    <th>Mode</th>
                    <th>Freshness</th>
                  </tr>
                </thead>
                <tbody>
                  {evidence.map((row) => (
                    <tr key={row.id}>
                      <td className="mono tiny">{formatDateTime(row.observedAt)}</td>
                      <td className="mono tiny">{row.kind}</td>
                      <td>
                        <StatusBadge status={row.supports ? "PASS" : "FAIL"} label={row.supports ? "Supports" : "Contradicts"} />
                      </td>
                      <td className="small">{row.summary}</td>
                      <td className="mono tiny">{row.source}</td>
                      <td>
                        <ModeBadge mode={row.mode} />
                      </td>
                      <td className="tiny">{row.freshness}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "timeline" && (
        <Card title="Telemetry timeline" subtitle="ClickHouse incident timeline joined to this incident ID">
          {timeline.length === 0 ? (
            <EmptyState title="No timeline rows">
              No telemetry timeline rows are stored for this incident. This may mean the incident was operator-reported
              or ClickHouse was unavailable when the diagnosis ran.
            </EmptyState>
          ) : (
            <div className="timeline">
              {timeline.map((event) => (
                <div key={event.eventId} className="timeline-item">
                  <div className="timeline-title">{event.message}</div>
                  <div className="timeline-meta">
                    {formatDateTime(event.observedAt)} · {event.eventType} · {event.deviceId || "no-device"} ·{" "}
                    {event.mode}
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      )}

      {tab === "notes" && (
        <Card title="Operator notes" subtitle="Chronological notes stored as IncidentNote nodes">
          {hasRole("ADMIN", "OPERATOR", "ANALYST") && (
            <div className="row" style={{ marginBottom: 14, alignItems: "flex-end" }}>
              <div className="field" style={{ flex: 1 }}>
                <label>New note</label>
                <textarea
                  className="textarea"
                  value={newNote}
                  onChange={(event) => setNewNote(event.target.value)}
                  maxLength={4000}
                  placeholder="Add an observation, action taken, or handover note."
                />
              </div>
              <button className="btn primary" onClick={() => void addNote()} disabled={busy || !newNote.trim()} type="button">
                <Send size={14} /> Add
              </button>
            </div>
          )}
          {notes.length === 0 ? (
            <EmptyState title="No notes yet" />
          ) : (
            <div className="stack">
              {notes.map((entry) => (
                <div key={entry.id} className="card" style={{ boxShadow: "none" }}>
                  <div className="card-body" style={{ padding: 12 }}>
                    <div className="row between">
                      <span className="small strong">{entry.author || "unknown"}</span>
                      <span className="tiny dim mono">{relativeTime(entry.createdAt)}</span>
                    </div>
                    <p className="small muted" style={{ marginTop: 5, whiteSpace: "pre-wrap" }}>
                      {entry.body}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      )}

      {tab === "recovery" && (
        <Card
          title="Recovery actions"
          subtitle="Allowlisted, bounded actions. Execution requires approval and a configured live adapter."
          tight
          actions={
            <Link className="btn small" to={`/recovery?incident=${incident.id}`}>
              Propose action
            </Link>
          }
        >
          {recoveries.length === 0 ? (
            <EmptyState title="No recovery actions proposed" />
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Action</th>
                    <th>Status</th>
                    <th>Target</th>
                    <th>Verification</th>
                    <th>Requested by</th>
                    <th>Created</th>
                  </tr>
                </thead>
                <tbody>
                  {recoveries.map((action) => (
                    <tr key={action.id}>
                      <td className="mono small">{action.actionType}</td>
                      <td>
                        <StatusBadge status={action.status} />
                      </td>
                      <td className="mono tiny">{action.targetDeviceId || "—"}</td>
                      <td>
                        <StatusBadge status={action.verificationStatus || "UNAVAILABLE"} />
                      </td>
                      <td className="tiny">{action.requestedBy || "—"}</td>
                      <td className="mono tiny">{formatDateTime(action.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}
    </>
  );
}
