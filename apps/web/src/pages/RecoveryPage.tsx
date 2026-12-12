import { Ban, CheckCircle2, Play, Plus, RefreshCw, ShieldCheck, Wrench } from "lucide-react";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import {
  Card,
  EmptyState,
  ErrorState,
  Field,
  LoadingState,
  Modal,
  Notice,
  PageHeader,
  StatCard,
  StatusBadge,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";
import { formatDateTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";
import type { RecoveryAction, RecoveryView } from "../lib/types";

export function RecoveryPage() {
  const { hasRole } = useAuth();
  const [params] = useSearchParams();
  const [proposing, setProposing] = useState(false);
  const [presetIncident, setPresetIncident] = useState(params.get("incident") ?? "");
  const [actionType, setActionType] = useState("");
  const [targetDeviceId, setTargetDeviceId] = useState("");
  const [interfaceName, setInterfaceName] = useState("");
  const [configurationId, setConfigurationId] = useState("");
  const [serviceId, setServiceId] = useState("");
  const [rationale, setRationale] = useState("");
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [selected, setSelected] = useState<RecoveryView | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const actions = useAsync(() => api.recovery.actions(), []);
  const timeline = useAsync(() => api.recovery.timeline(80), []);
  const incidents = useAsync(() => api.incidents.list({ size: 100 }), []);
  const devices = useAsync(() => api.devices.options(), []);
  const allowedActions = actions.data?.allowedActions ?? [];
  const selectedActionType = allowedActions.includes(actionType) ? actionType : (allowedActions[0] ?? "");

  async function refreshAll() {
    timeline.reload();
    actions.reload();
    if (selected) await openAction(selected.action.id);
  }

  async function openAction(id: string) {
    setActionError(null);
    try {
      setSelected(await api.recovery.view(id));
    } catch (cause) {
      setActionError(cause instanceof Error ? cause.message : String(cause));
    }
  }

  async function propose(event: React.FormEvent) {
    event.preventDefault();
    if (!selectedActionType) {
      setFormError("The server has not approved any recovery actions for this environment.");
      return;
    }
    if (!presetIncident) {
      setFormError("Select the incident this action addresses.");
      return;
    }
    setBusy(true);
    setFormError(null);
    const parameters: Record<string, unknown> = {};
    if (selectedActionType === "INTERFACE_RESTORE") parameters.interfaceName = interfaceName;
    if (selectedActionType === "CONFIG_ROLLBACK") parameters.configurationId = configurationId;
    if (selectedActionType === "SERVICE_RESTART") parameters.serviceId = serviceId;
    try {
      const view = await api.recovery.propose(presetIncident, {
        actionType: selectedActionType,
        targetDeviceId: targetDeviceId || undefined,
        parameters,
        rationale,
      });
      setProposing(false);
      setSelected(view);
      setRationale("");
      timeline.reload();
    } catch (cause) {
      setFormError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  async function run(kind: "approve" | "reject" | "execute" | "verify") {
    if (!selected) return;
    setBusy(true);
    setActionError(null);
    try {
      const id = selected.action.id;
      const view =
        kind === "approve"
          ? await api.recovery.approve(id)
          : kind === "reject"
            ? await api.recovery.reject(id)
            : kind === "execute"
              ? await api.recovery.execute(id)
              : await api.recovery.verify(id);
      setSelected(view);
      timeline.reload();
    } catch (cause) {
      setActionError(cause instanceof Error ? cause.message : String(cause));
      // Re-read state so the UI reflects the server's authoritative status after a refused action.
      await openAction(selected.action.id);
    } finally {
      setBusy(false);
    }
  }

  const canPropose = hasRole("ADMIN", "OPERATOR");
  const canApprove = hasRole("ADMIN");
  const canVerify = hasRole("ADMIN", "OPERATOR");

  return (
    <>
      <PageHeader
        title="Recovery"
        description="Allowlisted, bounded recovery actions. Every action requires a written rationale, explicit approval and a live lab control adapter before execution. Verification only uses independent ClickHouse probe evidence."
        actions={
          <>
            <button className="btn" onClick={() => void refreshAll()} type="button">
              <RefreshCw size={14} /> Refresh
            </button>
            {canPropose && (
              <button
                className="btn primary"
                onClick={() => setProposing(true)}
                type="button"
                disabled={actions.loading || Boolean(actions.error) || allowedActions.length === 0}
                title={actions.error ? "Recovery actions could not be loaded." : allowedActions.length === 0 ? "The server has not approved any recovery actions." : undefined}
              >
                <Plus size={14} /> Propose action
              </button>
            )}
          </>
        }
      />

      <div className="grid grid-4">
        <StatCard
          label="Allowlisted actions"
          value={actions.error ? "Unavailable" : actions.loading && !actions.data ? "—" : allowedActions.length}
          foot="Server-approved scope"
        />
        <StatCard label="Actions recorded" value={timeline.data?.length ?? "—"} foot="Neo4j RecoveryAction nodes" tone="blue" />
        <StatCard
          label="Awaiting approval"
          value={(timeline.data ?? []).filter((action) => action.status === "PROPOSED").length}
          foot="Require an ADMIN decision"
          tone="warn"
        />
        <StatCard
          label="Executed"
          value={(timeline.data ?? []).filter((action) => action.status === "EXECUTED").length}
          foot="Independent verification required"
          tone="violet"
        />
      </div>

      {actions.error ? (
        <Notice tone="bad" title="Recovery actions unavailable">
          <span>{actions.error.message}</span>{" "}
          <button className="btn small" onClick={actions.reload} type="button">Retry</button>
        </Notice>
      ) : actions.data && allowedActions.length === 0 ? (
        <Notice tone="warn" title="No recovery actions are enabled">
          {actions.data.semantics || "The server has not approved any recovery actions for this environment."}
        </Notice>
      ) : (
        <Notice tone="warn" title="Execution honesty">
          This build has no live lab control adapter. Executing an approved action is refused and the action is marked
          FAILED — the console never reports a simulated success as a real recovery.
        </Notice>
      )}

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.4fr) minmax(0, 1fr)" }}>
        <Card
          title="Recovery timeline"
          subtitle="Newest stored actions; select a row to inspect and act"
          tight
          actions={
            <button className="btn ghost small" onClick={timeline.reload} type="button">
              <RefreshCw size={13} /> Reload
            </button>
          }
        >
          {timeline.loading && !timeline.data ? (
            <LoadingState label="Reading recovery actions…" />
          ) : timeline.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={timeline.error} onRetry={timeline.reload} />
            </div>
          ) : (timeline.data?.length ?? 0) === 0 ? (
            <EmptyState title="No recovery actions recorded">
              Propose an action from an incident to begin a verified recovery workflow.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Action</th>
                    <th>Status</th>
                    <th>Target</th>
                    <th>Verification</th>
                    <th>Created</th>
                  </tr>
                </thead>
                <tbody>
                  {timeline.data?.map((action: RecoveryAction) => (
                    <tr
                      key={action.id}
                      className="clickable"
                      onClick={() => void openAction(action.id)}
                      style={{
                        background: selected?.action.id === action.id ? "rgba(94,234,212,0.06)" : undefined,
                      }}
                    >
                      <td>
                        <span className="mono small strong">{action.actionType}</span>
                        <div className="tiny dim mono">{action.id}</div>
                      </td>
                      <td>
                        <StatusBadge status={action.status} />
                      </td>
                      <td className="mono tiny">{action.targetDeviceId || "—"}</td>
                      <td>
                        <StatusBadge status={action.verificationStatus || "UNAVAILABLE"} />
                      </td>
                      <td className="mono tiny">{formatDateTime(action.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>

        <Card title="Action detail" subtitle="State transitions are enforced by the backend">
          {actionError && (
            <Notice tone="bad" title="Action failed">
              {actionError}
            </Notice>
          )}
          {!selected ? (
            <EmptyState title="No action selected">
              Select a row from the timeline to inspect its parameters, approval state and verification evidence.
            </EmptyState>
          ) : (
            <div className="stack">
              <div className="row between">
                <span className="mono strong">{selected.action.actionType}</span>
                <StatusBadge status={selected.action.status} />
              </div>
              <dl className="kv">
                <dt>Incident</dt>
                <dd>
                  <Link className="mono" to={`/incidents/${selected.action.incidentId}`}>
                    {selected.action.incidentId}
                  </Link>
                </dd>
                <dt>Target device</dt>
                <dd className="mono tiny">{selected.action.targetDeviceId || "—"}</dd>
                <dt>Requested by</dt>
                <dd className="tiny">{selected.action.requestedBy || "—"}</dd>
                <dt>Approved by</dt>
                <dd className="tiny">{selected.action.approvedBy || "—"}</dd>
                <dt>Rationale</dt>
                <dd className="small">{selected.action.rationale || "—"}</dd>
                <dt>Parameters</dt>
                <dd className="mono tiny">{JSON.stringify(selected.action.parameters ?? {})}</dd>
                <dt>Failure reason</dt>
                <dd className="tiny">{selected.action.failureReason || "—"}</dd>
                <dt>Executed</dt>
                <dd className="mono tiny">{formatDateTime(selected.action.executedAt)}</dd>
              </dl>

              <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
                {canApprove && selected.action.status === "PROPOSED" && (
                  <>
                    <button className="btn primary small" disabled={busy} onClick={() => void run("approve")} type="button">
                      <CheckCircle2 size={13} /> Approve
                    </button>
                    <button className="btn danger small" disabled={busy} onClick={() => void run("reject")} type="button">
                      <Ban size={13} /> Reject
                    </button>
                  </>
                )}
                {canApprove && selected.action.status === "APPROVED" && (
                  <>
                    <button className="btn small" disabled={busy} onClick={() => void run("execute")} type="button">
                      <Play size={13} /> Execute (live only)
                    </button>
                    <button className="btn danger small" disabled={busy} onClick={() => void run("reject")} type="button">
                      <Ban size={13} /> Reject
                    </button>
                  </>
                )}
                {canVerify && selected.action.status === "EXECUTED" && (
                  <button className="btn primary small" disabled={busy} onClick={() => void run("verify")} type="button">
                    <ShieldCheck size={13} /> Verify with probes
                  </button>
                )}
              </div>

              <div>
                <div className="tiny dim" style={{ marginBottom: 6 }}>
                  Independent verification records
                </div>
                {selected.verifications.length === 0 ? (
                  <div className="empty" style={{ padding: "18px 0" }}>
                    No verification evidence yet. Verification is never inferred from the action intent.
                  </div>
                ) : (
                  <div className="stack" style={{ gap: 8 }}>
                    {selected.verifications.map((row) => (
                      <div key={row.id} className="card" style={{ boxShadow: "none" }}>
                        <div className="card-body" style={{ padding: 10 }}>
                          <div className="row between">
                            <StatusBadge status={row.success ? "PASS" : "FAIL"} />
                            <span className="tiny dim mono">{row.probeType}</span>
                          </div>
                          <div className="tiny dim" style={{ marginTop: 5 }}>
                            {row.detail}
                          </div>
                          <div className="tiny dim mono" style={{ marginTop: 4 }}>
                            {row.target} · {row.mode} · {formatDateTime(row.createdAt)}
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <p className="tiny dim">{selected.executionSemantics}</p>
            </div>
          )}
        </Card>
      </div>

      {proposing && (
        <Modal
          title="Propose a recovery action"
          onClose={() => setProposing(false)}
          footer={
            <>
              <button className="btn" onClick={() => setProposing(false)} type="button">
                Cancel
              </button>
              <button className="btn primary" form="propose-recovery" type="submit" disabled={busy || !selectedActionType}>
                {busy ? <span className="spinner" /> : <Wrench size={14} />} Propose
              </button>
            </>
          }
        >
          <form id="propose-recovery" className="stack" onSubmit={propose}>
            <Notice tone="info">
              Actions are allowlisted. Parameters are validated server-side; free-form commands and arbitrary targets
              are rejected.
            </Notice>
            <Field label="Incident">
              <select
                className="select"
                value={presetIncident}
                onChange={(event) => setPresetIncident(event.target.value)}
                required
              >
                <option value="">Select incident…</option>
                {(incidents.data?.items ?? []).map((incident) => (
                  <option key={incident.id} value={incident.id}>
                    {incident.title} ({incident.status})
                  </option>
                ))}
              </select>
            </Field>
            <div className="grid grid-2">
              <Field label="Action type">
                <select
                  className="select"
                  value={selectedActionType}
                  disabled={allowedActions.length === 0}
                  required
                  onChange={(event) => setActionType(event.target.value)}
                >
                  {allowedActions.length === 0 ? <option value="">No server-approved actions</option> : null}
                  {allowedActions.map((action) => (
                    <option key={action} value={action}>
                      {action}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Target device">
                <select
                  className="select"
                  value={targetDeviceId}
                  onChange={(event) => setTargetDeviceId(event.target.value)}
                >
                  <option value="">Not specified</option>
                  {(devices.data ?? []).map((device) => (
                    <option key={device.id} value={device.id}>
                      {device.name}
                    </option>
                  ))}
                </select>
              </Field>
            </div>
            {selectedActionType === "INTERFACE_RESTORE" && (
              <Field label="Interface name" hint="Must match an existing interface, e.g. eth1">
                <input className="input" value={interfaceName} onChange={(e) => setInterfaceName(e.target.value)} required />
              </Field>
            )}
            {selectedActionType === "CONFIG_ROLLBACK" && (
              <Field label="Configuration snapshot ID" hint="Use a stored, redacted snapshot ID">
                <input
                  className="input"
                  value={configurationId}
                  onChange={(e) => setConfigurationId(e.target.value)}
                  required
                />
              </Field>
            )}
            {selectedActionType === "SERVICE_RESTART" && (
              <Field label="Service ID" hint="Declared service identifier">
                <input className="input" value={serviceId} onChange={(e) => setServiceId(e.target.value)} required />
              </Field>
            )}
            <Field label="Rationale" hint="Required. Explain why this action is appropriate.">
              <textarea
                className="textarea"
                value={rationale}
                onChange={(event) => setRationale(event.target.value)}
                maxLength={2000}
                required
              />
            </Field>
            {formError && <div className="notice bad">{formError}</div>}
          </form>
        </Modal>
      )}
    </>
  );
}
