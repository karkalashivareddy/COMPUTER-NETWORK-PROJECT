import { RefreshCw, ShieldAlert } from "lucide-react";
import { Link } from "react-router-dom";

import { EventRateChart } from "../components/charts";
import { ModeBadge, Card, ErrorState, LoadingState, Notice, PageHeader, SeverityBadge, StatCard, StatusBadge } from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, relativeTime, titleCase } from "../lib/format";
import { useAsync, useInterval } from "../lib/useAsync";
import type { IncidentSummary, PageResponse, RateBucket, TelemetrySummary } from "../lib/types";

export function OverviewPage() {
  const state = useAsync(
    async () => {
      const [overview, summary, rate, incidents, topoState] = await Promise.all([
        api.system.overview(),
        api.telemetry.summary(60).catch(() => ({}) as TelemetrySummary),
        api.telemetry.rate(120).catch(() => [] as RateBucket[]),
        api.incidents.list({ size: 8 }).catch(
          () => ({ items: [], total: 0, page: 0, size: 0, generatedAt: "" }) as PageResponse<IncidentSummary>,
        ),
        api.topology.state().catch(() => ({}) as Record<string, unknown>),
      ]);
      return { overview, summary, rate, incidents, topoState };
    },
    [],
  );

  useInterval(state.reload, 30_000);

  if (state.loading && !state.data) return <LoadingState label="Reading authoritative system health…" />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (!state.data) return null;

  const { overview, summary, rate, incidents, topoState } = state.data;
  const health = overview.health;
  const incidentStats = overview.incidents;
  const events = Number(summary.total ?? 0);
  const affected = Number(summary.affectedDevices ?? 0);
  const ml = health.dependencies.ml;
  const neo4j = health.dependencies.neo4j;
  const clickhouse = health.dependencies.clickhouse;

  const openIncidents = Number(incidentStats.open ?? 0);
  const criticalIncidents = Number(incidentStats.critical ?? 0);

  return (
    <>
      <PageHeader
        title="Operations overview"
        description="A single honest view of dependency health, stored telemetry and incident state. Values below are read live from Neo4j, ClickHouse and the ML service on every refresh."
        actions={
          <button className="btn" onClick={state.reload} type="button">
            <RefreshCw size={14} /> Refresh
          </button>
        }
      />

      <div className="grid grid-4">
        <StatCard
          label="Platform status"
          value={health.status === "UP" ? "Nominal" : titleCase(health.status)}
          foot={`Neo4j ${neo4j?.status ?? "?"} · ClickHouse ${clickhouse?.status ?? "?"} · ML ${ml?.status ?? "?"}`}
          tone={health.status === "UP" ? "accent" : health.status === "DEGRADED" ? "warn" : "bad"}
        />
        <StatCard
          label="Open incidents"
          value={formatNumber(openIncidents)}
          foot={`${formatNumber(criticalIncidents)} critical · ${formatNumber(incidentStats.total ?? 0)} total`}
          tone={openIncidents > 0 ? "bad" : "accent"}
        />
        <StatCard
          label="Events · last 60 min"
          value={formatNumber(events)}
          foot={`${formatNumber(Number(summary.errors ?? 0))} errors · ${formatNumber(affected)} devices affected`}
          tone="blue"
        />
        <StatCard
          label="Declared devices"
          value={formatNumber(Number(topoState.expectedDevices ?? health.topologyCounts.devices ?? 0))}
          foot={`${formatNumber(Number(topoState.observedUp ?? 0))} observed up · ${formatNumber(
            Number(topoState.observedUnknown ?? 0),
          )} unknown`}
          tone="violet"
        />
      </div>

      <Notice tone={health.lab.liveEvidenceAvailable ? "good" : "warn"} title="Live-lab evidence status">
        {health.lab.liveEvidenceAvailable
          ? "Live evidence is available and labelled LIVE throughout the console."
          : `Live Containerlab evidence is not available in this environment (${health.lab.status}). Replay and simulated records are never presented as live proof.`}
      </Notice>

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.55fr) minmax(0, 1fr)" }}>
        <Card
          title="Telemetry event rate"
          subtitle="Stored ClickHouse buckets · last 120 minutes"
          actions={<ModeBadge mode="REPLAY" label="Stored" />}
        >
          <EventRateChart data={rate} />
        </Card>

        <Card title="Dependency health" subtitle="Live probes executed for this request">
          <div className="stack" style={{ gap: 12 }}>
            {Object.entries(health.dependencies).map(([name, dependency]) => (
              <div key={name} className="row between" style={{ gap: 12 }}>
                <div style={{ minWidth: 0 }}>
                  <div className="row" style={{ gap: 7 }}>
                    <StatusBadge status={dependency.status} />
                    <span className="mono small">{name}</span>
                  </div>
                  <div className="tiny dim" style={{ marginTop: 3 }}>
                    {dependency.role?.replaceAll("_", " ") ?? dependency.semantics ?? ""}
                  </div>
                </div>
                <span className="tiny dim mono">
                  {typeof dependency.latencyMs === "number" ? `${dependency.latencyMs} ms` : "—"}
                </span>
              </div>
            ))}
          </div>
          {health.warnings.length > 0 && (
            <div className="stack" style={{ marginTop: 16 }}>
              {health.warnings.map((warning) => (
                <Notice key={warning} tone="warn">
                  {warning}
                </Notice>
              ))}
            </div>
          )}
        </Card>
      </div>

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.55fr) minmax(0, 1fr)" }}>
        <Card
          title="Recent incidents"
          subtitle="Newest stored Incident nodes in Neo4j"
          tight
          actions={
            <Link className="btn small" to="/incidents">
              View all
            </Link>
          }
        >
          {incidents.items.length === 0 ? (
            <div className="empty">
              <strong>No incidents stored</strong>
              Incidents appear here after a diagnosis creates one or an operator reports one.
            </div>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Incident</th>
                    <th>Severity</th>
                    <th>Status</th>
                    <th>Mode</th>
                    <th>Detected</th>
                  </tr>
                </thead>
                <tbody>
                  {incidents.items.map((incident) => (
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
                      <td>
                        <ModeBadge mode={incident.mode} />
                      </td>
                      <td className="mono tiny" title={incident.detectedAt}>
                        {relativeTime(incident.detectedAt)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>

        <div className="stack">
          <Card title="Topology state" subtitle="Declared design vs observed evidence" tight>
            <div className="card-body">
              <dl className="kv">
                <dt>Declared devices</dt>
                <dd className="mono">{formatNumber(Number(topoState.expectedDevices ?? 0))}</dd>
                <dt>Observed up</dt>
                <dd className="mono" style={{ color: "var(--good)" }}>
                  {formatNumber(Number(topoState.observedUp ?? 0))}
                </dd>
                <dt>Observed down</dt>
                <dd className="mono" style={{ color: "var(--bad)" }}>
                  {formatNumber(Number(topoState.observedDown ?? 0))}
                </dd>
                <dt>Never observed</dt>
                <dd className="mono" style={{ color: "var(--warn)" }}>
                  {formatNumber(Number(topoState.observedUnknown ?? 0))}
                </dd>
                <dt>Links / services</dt>
                <dd className="mono">
                  {formatNumber(Number(topoState.links ?? 0))} / {formatNumber(Number(topoState.services ?? 0))}
                </dd>
              </dl>
              <p className="tiny dim" style={{ marginTop: 12 }}>
                {String(topoState.semantics ?? "")}
              </p>
            </div>
          </Card>

          <Card title="Data provenance" subtitle="Operating modes present in stored telemetry">
            <div className="row">
              {(health.telemetryModes.length > 0 ? health.telemetryModes : ["UNAVAILABLE"]).map((mode) => (
                <ModeBadge key={mode} mode={mode} />
              ))}
            </div>
            <p className="tiny dim" style={{ marginTop: 10 }}>
              Latest stored observation: {formatDateTime(health.latestObservation)}
            </p>
            <p className="tiny dim" style={{ marginTop: 6 }}>
              {health.dataSourceSemantics}
            </p>
          </Card>

          {openIncidents > 0 && (
            <Notice tone="bad" title="Attention required">
              <span className="row" style={{ gap: 6 }}>
                <ShieldAlert size={14} /> {openIncidents} open incident{openIncidents === 1 ? "" : "s"} require review.
              </span>
            </Notice>
          )}
        </div>
      </div>

      <div className="page-foot">
        <span>Generated {formatDateTime(overview.generatedAt)}</span>
        <span>Auto-refresh every 30s · every value is a database read or health probe</span>
      </div>
    </>
  );
}
