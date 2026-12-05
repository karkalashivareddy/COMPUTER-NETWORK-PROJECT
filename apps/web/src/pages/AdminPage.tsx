import { FlaskConical, RefreshCw, ShieldCheck, UserPlus, Users } from "lucide-react";
import { useState } from "react";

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
  Tabs,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";
import { formatDateTime, relativeTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";

type Tab = "audit" | "users" | "lab";

const ALL_ROLES = ["ADMIN", "OPERATOR", "ANALYST", "VIEWER"];

export function AdminPage() {
  const { hasRole } = useAuth();
  const [tab, setTab] = useState<Tab>("audit");
  const [creating, setCreating] = useState(false);
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [form, setForm] = useState({ email: "", displayName: "", password: "", roles: ["VIEWER"] as string[] });

  const audit = useAsync(() => api.admin.audit(200), []);
  const users = useAsync(() => api.admin.users(), []);
  const lab = useAsync(() => api.admin.labStatus(), []);

  if (!hasRole("ADMIN")) {
    return (
      <Card title="Administration is restricted">
        <Notice tone="warn">
          Only an ADMIN can read the audit trail or manage users. The backend enforces this; the console does not mask
          the restriction.
        </Notice>
      </Card>
    );
  }

  async function createUser(event: React.FormEvent) {
    event.preventDefault();
    if (form.password.length < 12) {
      setFormError("Password must be at least 12 characters.");
      return;
    }
    if (form.roles.length === 0) {
      setFormError("Select at least one role.");
      return;
    }
    setBusy(true);
    setFormError(null);
    try {
      await api.admin.createUser({
        email: form.email,
        displayName: form.displayName,
        password: form.password,
        roles: form.roles,
      });
      setCreating(false);
      setForm({ email: "", displayName: "", password: "", roles: ["VIEWER"] });
      users.reload();
      audit.reload();
    } catch (cause) {
      setFormError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  function toggleRole(role: string) {
    setForm((previous) => ({
      ...previous,
      roles: previous.roles.includes(role) ? previous.roles.filter((item) => item !== role) : [...previous.roles, role],
    }));
  }

  const labHealth = (lab.data?.health ?? {}) as Record<string, unknown>;

  return (
    <>
      <PageHeader
        title="Administration"
        description="Audit trail, user provisioning and lab status. Every listed action is a stored record; nothing is synthesised for presentation."
        actions={
          <>
            <button
              className="btn"
              onClick={() => {
                audit.reload();
                users.reload();
                lab.reload();
              }}
              type="button"
            >
              <RefreshCw size={14} /> Refresh
            </button>
            <button className="btn primary" onClick={() => setCreating(true)} type="button">
              <UserPlus size={14} /> New user
            </button>
          </>
        }
      />

      <div className="grid grid-4">
        <StatCard label="Users" value={users.data?.length ?? "—"} foot="Neo4j User nodes" />
        <StatCard label="Audit entries" value={audit.data?.length ?? "—"} foot="Newest 200 records" tone="blue" />
        <StatCard
          label="Lab status"
          value={String(labHealth.status ?? "—")}
          tone={String(labHealth.status) === "LIVE" ? "accent" : "warn"}
          foot="Containerlab evidence"
        />
        <StatCard
          label="Live evidence"
          value={labHealth.liveEvidenceAvailable ? "Available" : "Unavailable"}
          tone={labHealth.liveEvidenceAvailable ? "accent" : "bad"}
          foot="Never inferred from replay"
        />
      </div>

      <div className="row between">
        <Tabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { id: "audit", label: `Audit (${audit.data?.length ?? 0})` },
            { id: "users", label: `Users (${users.data?.length ?? 0})` },
            { id: "lab", label: "Lab status" },
          ]}
        />
      </div>

      {tab === "audit" && (
        <Card title="Audit trail" subtitle="Append-only records written by the backend" tight>
          {audit.loading && !audit.data ? (
            <LoadingState label="Reading audit records…" />
          ) : audit.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={audit.error} onRetry={audit.reload} />
            </div>
          ) : (audit.data?.length ?? 0) === 0 ? (
            <EmptyState title="No audit records" />
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>When</th>
                    <th>Actor</th>
                    <th>Action</th>
                    <th>Resource</th>
                    <th>Outcome</th>
                    <th>Correlation</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {audit.data?.map((row) => (
                    <tr key={row.id}>
                      <td className="mono tiny" title={row.createdAt}>
                        {relativeTime(row.createdAt)}
                      </td>
                      <td className="mono tiny">{row.actor || "—"}</td>
                      <td className="mono small">{row.action}</td>
                      <td className="mono tiny">
                        {row.resourceType}
                        {row.resourceId ? `:${row.resourceId}` : ""}
                      </td>
                      <td>
                        <StatusBadge
                          status={
                            row.outcome === "SUCCESS" || row.outcome === "PASS"
                              ? "PASS"
                              : row.outcome === "BLOCKED"
                                ? "BLOCKED"
                                : row.outcome
                          }
                          label={row.outcome}
                        />
                      </td>
                      <td className="mono tiny">{row.correlationId || "—"}</td>
                      <td className="tiny" title={typeof row.details === "string" ? row.details : JSON.stringify(row.details ?? {})}>
                        {typeof row.details === "string"
                          ? row.details
                          : JSON.stringify(row.details ?? {}).slice(0, 90)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "users" && (
        <Card title="Users" subtitle="Accounts stored in Neo4j with hashed credentials" tight>
          {users.loading && !users.data ? (
            <LoadingState label="Reading users…" />
          ) : users.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={users.error} onRetry={users.reload} />
            </div>
          ) : (users.data?.length ?? 0) === 0 ? (
            <EmptyState title="No users" />
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Email</th>
                    <th>Display name</th>
                    <th>Roles</th>
                    <th>ID</th>
                  </tr>
                </thead>
                <tbody>
                  {users.data?.map((user) => (
                    <tr key={user.id}>
                      <td className="mono small">{user.email}</td>
                      <td>{user.displayName}</td>
                      <td>
                        <span className="row" style={{ gap: 5 }}>
                          {(user.roles ?? []).map((role) => (
                            <span className="pill" key={role}>
                              {role}
                            </span>
                          ))}
                        </span>
                      </td>
                      <td className="mono tiny">{user.id}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "lab" && (
        <div className="grid grid-2">
          <Card
            title="Live lab status"
            subtitle="Reported by the backend health probe"
            actions={<ModeBadge mode={String(labHealth.status ?? "UNAVAILABLE")} />}
          >
            {lab.loading && !lab.data ? (
              <LoadingState />
            ) : lab.error ? (
              <ErrorState error={lab.error} onRetry={lab.reload} />
            ) : (
              <>
                <dl className="kv">
                  <dt>Status</dt>
                  <dd>{String(labHealth.status ?? "—")}</dd>
                  <dt>Reason</dt>
                  <dd className="small">{String(labHealth.reason ?? "—")}</dd>
                  <dt>Live evidence</dt>
                  <dd>
                    <StatusBadge status={labHealth.liveEvidenceAvailable ? "PASS" : "FAIL"} label={labHealth.liveEvidenceAvailable ? "Available" : "Unavailable"} />
                  </dd>
                </dl>
                <Notice tone="warn" title="Evidence rule">
                  {String(lab.data?.semantics ?? "Replay and simulated records are never presented as live proof.")}
                </Notice>
              </>
            )}
          </Card>

          <Card title="Experiments" subtitle="Stored telemetry provenance" actions={<FlaskConical size={15} className="dim" />}>
            {(() => {
              const experiments = (lab.data?.experiments ?? {}) as Record<string, unknown>;
              const rows = (experiments.experiments ?? []) as Record<string, unknown>[];
              if (rows.length === 0) {
                return <EmptyState title="No experiments recorded" />;
              }
              return (
                <div className="table-wrap">
                  <table className="table">
                    <thead>
                      <tr>
                        <th>Experiment</th>
                        <th>Modes</th>
                        <th className="num">Events</th>
                      </tr>
                    </thead>
                    <tbody>
                      {rows.map((row) => (
                        <tr key={String(row.experimentId)}>
                          <td className="mono tiny">{String(row.experimentId)}</td>
                          <td>
                            <span className="row" style={{ gap: 5 }}>
                              {((row.modes as string[]) ?? []).map((mode) => (
                                <ModeBadge key={mode} mode={mode} />
                              ))}
                            </span>
                          </td>
                          <td className="num mono tiny">{String(row.events ?? "—")}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              );
            })()}
          </Card>

          <Card title="Evidence handling" subtitle="What the system will and will not claim">
            <ul className="small muted" style={{ margin: 0, paddingLeft: 18, lineHeight: 1.8 }}>
              <li>Live evidence requires a real Containerlab run with LIVE-labelled records.</li>
              <li>Replay and simulated datasets are labelled as such and scored separately.</li>
              <li>Recovery execution is refused without a configured live control adapter.</li>
              <li>Verification requires independent probe evidence, not action intent.</li>
            </ul>
          </Card>

          <Card title="Audit coverage" subtitle="Security-relevant events recorded">
            <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
              {["LOGIN", "LOGOUT", "INCIDENT_CREATED", "RECOVERY_PROPOSED", "RECOVERY_APPROVED", "RECOVERY_VERIFIED"].map(
                (action) => (
                  <span className="pill" key={action}>
                    <ShieldCheck size={11} /> {action}
                  </span>
                ),
              )}
            </div>
            <div className="tiny dim" style={{ marginTop: 12 }}>
              Latest record: {formatDateTime(String((audit.data?.[0]?.createdAt as string) ?? ""))}
            </div>
          </Card>
        </div>
      )}

      {creating && (
        <Modal
          title="Provision a user"
          onClose={() => setCreating(false)}
          footer={
            <>
              <button className="btn" onClick={() => setCreating(false)} type="button">
                Cancel
              </button>
              <button className="btn primary" form="create-user" type="submit" disabled={busy}>
                {busy ? <span className="spinner" /> : <UserPlus size={14} />} Create user
              </button>
            </>
          }
        >
          <form id="create-user" className="stack" onSubmit={createUser}>
            <Notice tone="info">
              The password is hashed by the backend before storage. It is never written to logs or the audit detail.
            </Notice>
            <Field label="Work email">
              <input
                className="input"
                type="email"
                value={form.email}
                onChange={(event) => setForm({ ...form, email: event.target.value })}
                required
              />
            </Field>
            <Field label="Display name">
              <input
                className="input"
                value={form.displayName}
                onChange={(event) => setForm({ ...form, displayName: event.target.value })}
                required
                maxLength={120}
              />
            </Field>
            <Field label="Temporary password" hint="Minimum 12 characters">
              <input
                className="input"
                type="password"
                autoComplete="new-password"
                value={form.password}
                onChange={(event) => setForm({ ...form, password: event.target.value })}
                minLength={12}
                required
              />
            </Field>
            <div className="field">
              <label>Roles</label>
              <div className="row" style={{ gap: 10, flexWrap: "wrap" }}>
                {ALL_ROLES.map((role) => (
                  <label className="checkbox" key={role}>
                    <input type="checkbox" checked={form.roles.includes(role)} onChange={() => toggleRole(role)} />
                    {role}
                  </label>
                ))}
              </div>
            </div>
            {formError && <div className="notice bad">{formError}</div>}
          </form>
        </Modal>
      )}

      <div className="page-foot">
        <span className="row" style={{ gap: 6 }}>
          <Users size={12} /> Provisioning is audited as USER_PROVISIONED
        </span>
        <span className="row" style={{ gap: 6 }}>
          <SeverityBadge severity="INFO" /> Admin actions never bypass server-side authorization
        </span>
      </div>
    </>
  );
}
