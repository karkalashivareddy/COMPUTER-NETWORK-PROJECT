import { Plus, RefreshCw, Search, ShieldAlert } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import {
  Card,
  EmptyState,
  ErrorState,
  Field,
  LoadingState,
  Modal,
  ModeBadge,
  Notice,
  PageHeader,
  SeverityBadge,
  StatCard,
  StatusBadge,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, relativeTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";

export function IncidentsPage() {
  const { hasRole } = useAuth();
  const [status, setStatus] = useState("");
  const [severity, setSeverity] = useState("");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [form, setForm] = useState({ title: "", summary: "", severity: "MEDIUM", faultClass: "UNKNOWN", deviceId: "" });
  const size = 25;

  const incidents = useAsync(
    () => api.incidents.list({ status, severity, search, page, size }),
    [status, severity, search, page],
  );
  const stats = useAsync(() => api.incidents.stats(), []);
  const devices = useAsync(() => api.devices.options(), []);

  async function onCreate(event: React.FormEvent) {
    event.preventDefault();
    setSubmitting(true);
    setFormError(null);
    try {
      const created = await api.incidents.create({
        title: form.title,
        summary: form.summary,
        severity: form.severity,
        faultClass: form.faultClass,
        deviceId: form.deviceId || undefined,
      });
      setCreating(false);
      setForm({ title: "", summary: "", severity: "MEDIUM", faultClass: "UNKNOWN", deviceId: "" });
      incidents.reload();
      stats.reload();
      window.location.assign(`/incidents/${created.id}`);
    } catch (cause) {
      setFormError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setSubmitting(false);
    }
  }

  const pageCount = Math.max(1, Math.ceil((incidents.data?.total ?? 0) / size));

  return (
    <>
      <PageHeader
        title="Incidents"
        description="Incident lifecycle is owned by the Java backend and persisted in Neo4j. Newly reported incidents are explicitly labelled as operator-reported until telemetry evidence is attached."
        actions={
          <>
            <button className="btn" onClick={() => { incidents.reload(); stats.reload(); }} type="button">
              <RefreshCw size={14} /> Refresh
            </button>
            {hasRole("ADMIN", "OPERATOR", "ANALYST") && (
              <button className="btn primary" onClick={() => setCreating(true)} type="button">
                <Plus size={14} /> Report incident
              </button>
            )}
          </>
        }
      />

      <div className="grid grid-4">
        <StatCard label="Total" value={formatNumber(stats.data?.total ?? 0)} foot="Stored Incident nodes" />
        <StatCard label="Open" value={formatNumber(stats.data?.open ?? 0)} tone="warn" foot="Not yet resolved" />
        <StatCard label="Critical" value={formatNumber(stats.data?.critical ?? 0)} tone="bad" foot="Severity = CRITICAL" />
        <StatCard label="Resolved" value={formatNumber(stats.data?.resolved ?? 0)} foot="Severity = RESOLVED" />
      </div>

      <Card
        title="Incident queue"
        subtitle={`${formatNumber(incidents.data?.total ?? 0)} matching incidents`}
        actions={
          <div className="row" style={{ gap: 8 }}>
            <div style={{ position: "relative" }}>
              <Search size={14} style={{ position: "absolute", left: 10, top: 10, color: "var(--text-dim)" }} />
              <input
                className="input"
                aria-label="Search incidents by title, summary, or ID"
                style={{ paddingLeft: 30, width: 220 }}
                placeholder="Search title, summary, id…"
                value={search}
                onChange={(event) => {
                  setSearch(event.target.value);
                  setPage(0);
                }}
              />
            </div>
            <select className="select" style={{ width: 145 }} value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
              <option value="">All statuses</option>
              {["DETECTED", "CORRELATED", "DIAGNOSED", "ACKNOWLEDGED", "INVESTIGATING", "MITIGATED", "VERIFIED", "RESOLVED"].map((value) => (
                <option key={value} value={value}>
                  {value}
                </option>
              ))}
            </select>
            <select className="select" style={{ width: 135 }} value={severity} onChange={(e) => { setSeverity(e.target.value); setPage(0); }}>
              <option value="">All severities</option>
              {["CRITICAL", "HIGH", "MEDIUM", "LOW"].map((value) => (
                <option key={value} value={value}>
                  {value}
                </option>
              ))}
            </select>
          </div>
        }
        tight
      >
        {incidents.loading && !incidents.data ? (
          <LoadingState label="Reading incident queue…" />
        ) : incidents.error ? (
          <div style={{ padding: 16 }}>
            <ErrorState error={incidents.error} onRetry={incidents.reload} />
          </div>
        ) : (incidents.data?.items.length ?? 0) === 0 ? (
          <EmptyState title="No incidents matched">
            Adjust filters or report an incident. An empty queue is not evidence that no fault occurred.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Incident</th>
                  <th>Severity</th>
                  <th>Status</th>
                  <th>Fault class</th>
                  <th>Mode</th>
                  <th>Devices</th>
                  <th>Owner</th>
                  <th>Detected</th>
                </tr>
              </thead>
              <tbody>
                {incidents.data?.items.map((incident) => (
                  <tr key={incident.id} className="clickable">
                    <td>
                      <Link to={`/incidents/${incident.id}`} className="strong">
                        {incident.title}
                      </Link>
                      <div className="tiny dim mono">{incident.id}</div>
                    </td>
                    <td>
                      <SeverityBadge severity={incident.severity} />
                    </td>
                    <td>
                      <StatusBadge status={incident.status} />
                    </td>
                    <td className="mono tiny">{incident.faultClass}</td>
                    <td>
                      <ModeBadge mode={incident.mode} />
                    </td>
                    <td className="tiny">
                      {incident.affectedDevices.length > 0 ? incident.affectedDevices.join(", ") : "—"}
                    </td>
                    <td className="tiny">{incident.owner || "—"}</td>
                    <td className="mono tiny" title={incident.detectedAt}>
                      {relativeTime(incident.detectedAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {(incidents.data?.total ?? 0) > size && (
          <div className="row between" style={{ padding: "10px 16px", borderTop: "1px solid var(--border)" }}>
            <span className="tiny dim">
              Page {page + 1} of {pageCount}
            </span>
            <div className="row" style={{ gap: 8 }}>
              <button className="btn small" disabled={page === 0} onClick={() => setPage((value) => value - 1)} type="button">
                Previous
              </button>
              <button
                className="btn small"
                disabled={page + 1 >= pageCount}
                onClick={() => setPage((value) => value + 1)}
                type="button"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </Card>

      <Notice tone="info" title="Lifecycle semantics">
        Transitions are checked server-side. A diagnosis can move an incident to DIAGNOSED; only an operator can
        acknowledge or mitigate; resolution requires the state machine's allowed path. A failed transition is rejected,
        never silently coerced.
      </Notice>

      {creating && (
        <Modal
          title="Report an incident"
          onClose={() => setCreating(false)}
          footer={
            <>
              <button className="btn" onClick={() => setCreating(false)} type="button">
                Cancel
              </button>
              <button className="btn primary" type="submit" form="create-incident" disabled={submitting}>
                {submitting ? <span className="spinner" /> : <Plus size={14} />} Create
              </button>
            </>
          }
        >
          <form id="create-incident" className="stack" onSubmit={onCreate}>
            <Notice tone="warn">
              This creates an <strong>operator-reported</strong> incident with mode OFFLINE. It is not telemetry-verified.
            </Notice>
            <Field label="Title">
              <input className="input" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} required maxLength={200} />
            </Field>
            <Field label="Summary">
              <textarea
                className="textarea"
                value={form.summary}
                onChange={(e) => setForm({ ...form, summary: e.target.value })}
                maxLength={4000}
                placeholder="What was observed, by whom, and how?"
              />
            </Field>
            <div className="grid grid-2">
              <Field label="Severity">
                <select className="select" value={form.severity} onChange={(e) => setForm({ ...form, severity: e.target.value })}>
                  {["CRITICAL", "HIGH", "MEDIUM", "LOW"].map((value) => (
                    <option key={value} value={value}>
                      {value}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Fault class">
                <select className="select" value={form.faultClass} onChange={(e) => setForm({ ...form, faultClass: e.target.value })}>
                  {["UNKNOWN", "LINK_FAILURE", "HIGH_LATENCY", "PACKET_LOSS", "DNS_FAILURE", "ROUTING_LOOP", "CONFIG_DRIFT", "SERVICE_DOWN", "CAPACITY_SATURATION", "HEALTHY"].map((value) => (
                    <option key={value} value={value}>
                      {value}
                    </option>
                  ))}
                </select>
              </Field>
            </div>
            <Field label="Device (optional)">
              <select className="select" value={form.deviceId} onChange={(e) => setForm({ ...form, deviceId: e.target.value })}>
                <option value="">Not linked to a device</option>
                {(devices.data ?? []).map((device) => (
                  <option key={device.id} value={device.id}>
                    {device.name}
                  </option>
                ))}
              </select>
            </Field>
            {formError && <div className="notice bad">{formError}</div>}
          </form>
        </Modal>
      )}

      <div className="page-foot">
        <span>Generated {formatDateTime(stats.data?.generatedAt ?? null)}</span>
        <span className="row" style={{ gap: 6 }}>
          <ShieldAlert size={12} /> Backend source: {stats.data?.source ?? "NEO4J.Incident"}
        </span>
      </div>
    </>
  );
}
