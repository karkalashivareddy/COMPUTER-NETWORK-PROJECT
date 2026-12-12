import { Download, FileText, RefreshCw, Search } from "lucide-react";
import { useState } from "react";

import {
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  ModeBadge,
  Notice,
  PageHeader,
  SeverityBadge,
  StatCard,
  StatusBadge,
  Tabs,
} from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, formatNumber, truncate } from "../lib/format";
import { useAsync } from "../lib/useAsync";

type Tab = "overview" | "experiments" | "incident";

interface ExperimentRow {
  experimentId: string;
  modes: string[];
  events: number;
  firstObservation: string;
  lastObservation: string;
}

export function ReportsPage() {
  const [tab, setTab] = useState<Tab>("overview");
  const [incidentId, setIncidentId] = useState("");
  const [report, setReport] = useState<Record<string, unknown> | null>(null);
  const [reportError, setReportError] = useState<string | null>(null);
  const [reportBusy, setReportBusy] = useState(false);

  const overview = useAsync(() => api.reports.overview(), []);
  const experiments = useAsync(() => api.reports.experiments(), []);
  const models = useAsync(() => api.reports.models().catch(() => null), []);

  async function loadIncidentReport() {
    if (!incidentId.trim()) {
      setReportError("Enter an incident ID.");
      return;
    }
    setReportBusy(true);
    setReportError(null);
    try {
      setReport(await api.reports.incident(incidentId.trim()));
    } catch (cause) {
      setReport(null);
      setReportError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setReportBusy(false);
    }
  }

  function download(value: Record<string, unknown>, filename: string) {
    const blob = new Blob([JSON.stringify(value, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = filename;
    anchor.click();
    URL.revokeObjectURL(url);
  }

  const overviewData = overview.data;
  const incidentStats = (overviewData?.incidentStats ?? {}) as Record<string, unknown>;
  const telemetrySummary = (overviewData?.telemetrySummary ?? {}) as Record<string, unknown>;
  const model = (overviewData?.model ?? {}) as Record<string, unknown>;
  const recentIncidents = (overviewData?.recentIncidents ?? []) as Record<string, unknown>[];
  const experimentRows = ((experiments.data?.experiments ?? []) as ExperimentRow[]);

  return (
    <>
      <PageHeader
        title="Reports"
        description="Evidence exports gathered from Neo4j, ClickHouse and the ML service. Reports state their provenance and limitations; nothing is computed in the browser."
        actions={
          <button
            className="btn"
            onClick={() => {
              overview.reload();
              experiments.reload();
              models.reload();
            }}
            type="button"
          >
            <RefreshCw size={14} /> Refresh
          </button>
        }
      />

      <div className="row between">
        <Tabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { id: "overview", label: "System overview" },
            { id: "experiments", label: `Experiments (${experimentRows.length})` },
            { id: "incident", label: "Incident report" },
          ]}
        />
        <span className="tiny dim">All reports are JSON exports of stored records</span>
      </div>

      {tab === "overview" && (
        <>
          {overview.loading && !overviewData ? (
            <LoadingState label="Assembling overview report…" />
          ) : overview.error ? (
            <ErrorState error={overview.error} onRetry={overview.reload} />
          ) : (
            <>
              <div className="grid grid-4">
                <StatCard label="Incidents (total)" value={formatNumber(Number(incidentStats.total ?? 0))} />
                <StatCard
                  label="Open incidents"
                  value={formatNumber(Number(incidentStats.open ?? 0))}
                  tone="warn"
                />
                <StatCard
                  label="Events · 60 min"
                  value={formatNumber(Number(telemetrySummary.total ?? 0))}
                  tone="blue"
                />
                <StatCard
                  label="ML status"
                  value={String(model.status ?? "UNAVAILABLE")}
                  tone={String(model.status) === "AVAILABLE" ? "accent" : "bad"}
                  foot={String(model.service ?? "")}
                />
              </div>

              <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.3fr) minmax(0, 1fr)" }}>
                <Card
                  title="Recent incidents"
                  subtitle="Newest stored Incident nodes"
                  tight
                  actions={
                    overviewData && (
                      <button
                        className="btn ghost small"
                        onClick={() => download(overviewData as Record<string, unknown>, "netsentinel-overview.json")}
                        type="button"
                      >
                        <Download size={13} /> Export JSON
                      </button>
                    )
                  }
                >
                  {recentIncidents.length === 0 ? (
                    <EmptyState title="No incidents stored" />
                  ) : (
                    <div className="table-wrap">
                      <table className="table">
                        <thead>
                          <tr>
                            <th>Incident</th>
                            <th>Severity</th>
                            <th>Status</th>
                            <th>Detected</th>
                          </tr>
                        </thead>
                        <tbody>
                          {recentIncidents.map((row) => (
                            <tr key={String(row.id)}>
                              <td>
                                <div className="strong">{String(row.title ?? row.id ?? "")}</div>
                                <div className="tiny dim mono">{String(row.id ?? "")}</div>
                              </td>
                              <td>
                                <SeverityBadge severity={String(row.severity ?? "INFO")} />
                              </td>
                              <td>
                                <StatusBadge status={String(row.status ?? "UNKNOWN")} />
                              </td>
                              <td className="mono tiny">{formatDateTime(String(row.detectedAt ?? ""))}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </Card>

                <Card title="Report provenance" subtitle="Stated limitations of this build">
                  <dl className="kv">
                    <dt>Report type</dt>
                    <dd className="mono tiny">{String(overviewData?.reportType ?? "")}</dd>
                    <dt>Generated</dt>
                    <dd className="mono tiny">{formatDateTime(String(overviewData?.generatedAt ?? ""))}</dd>
                    <dt>Telemetry source</dt>
                    <dd className="mono tiny">ClickHouse netsentinel.normalized_events</dd>
                    <dt>Topology source</dt>
                    <dd className="mono tiny">Neo4j declared graph</dd>
                    <dt>Model source</dt>
                    <dd className="mono tiny">
                      <StatusBadge status={String(model.status ?? "UNAVAILABLE")} />
                    </dd>
                  </dl>
                  <Notice tone="warn" title="Limitations">
                    {String(model.semantics ?? "Model metadata is only shown when the ML service responds.")}
                  </Notice>
                </Card>
              </div>
            </>
          )}
        </>
      )}

      {tab === "experiments" && (
        <Card
          title="Experiment provenance"
          subtitle={String(experiments.data?.semantics ?? "Stored experiment IDs and their operating modes")}
          tight
          actions={
            experiments.data && (
              <button
                className="btn ghost small"
                onClick={() => download(experiments.data ?? {}, "netsentinel-experiments.json")}
                type="button"
              >
                <Download size={13} /> Export
              </button>
            )
          }
        >
          {experiments.loading && !experiments.data ? (
            <LoadingState label="Reading experiment provenance…" />
          ) : experiments.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={experiments.error} onRetry={experiments.reload} />
            </div>
          ) : experimentRows.length === 0 ? (
            <EmptyState title="No experiments recorded">
              The offline replay generator stamps a SIMULATED_OFFLINE experiment ID on every record. None exist yet.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Experiment</th>
                    <th>Modes</th>
                    <th className="num">Events</th>
                    <th>First observation</th>
                    <th>Last observation</th>
                  </tr>
                </thead>
                <tbody>
                  {experimentRows.map((row) => (
                    <tr key={row.experimentId}>
                      <td className="mono small">{row.experimentId}</td>
                      <td>
                        <span className="row" style={{ gap: 5 }}>
                          {(row.modes ?? []).map((mode) => (
                            <ModeBadge key={mode} mode={mode} />
                          ))}
                        </span>
                      </td>
                      <td className="num mono tiny">{formatNumber(row.events)}</td>
                      <td className="mono tiny">{formatDateTime(row.firstObservation)}</td>
                      <td className="mono tiny">{formatDateTime(row.lastObservation)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "incident" && (
        <div className="stack">
          <Card title="Post-incident report" subtitle="Full evidence bundle for one incident">
            <div className="row" style={{ gap: 10 }}>
              <div style={{ position: "relative", flex: 1, maxWidth: 420 }}>
                <Search size={14} style={{ position: "absolute", left: 10, top: 10, color: "var(--text-dim)" }} />
                <input
                  className="input"
                  style={{ paddingLeft: 30 }}
                  placeholder="Incident ID (e.g. inc-…)"
                  value={incidentId}
                  onChange={(event) => setIncidentId(event.target.value)}
                />
              </div>
              <button className="btn primary" onClick={() => void loadIncidentReport()} disabled={reportBusy} type="button">
                {reportBusy ? <span className="spinner" /> : <FileText size={14} />} Generate
              </button>
              {report && (
                <button
                  className="btn"
                  onClick={() => download(report, `netsentinel-${incidentId}.json`)}
                  type="button"
                >
                  <Download size={14} /> Download
                </button>
              )}
            </div>
            {reportError && (
              <div className="notice bad" style={{ marginTop: 12 }}>
                {reportError}
              </div>
            )}
          </Card>

          {report ? (
            <Card title="Generated report" subtitle={`Report type ${String(report.reportType ?? "")}`}>
              <div className="row" style={{ gap: 8, marginBottom: 12 }}>
                <span className="pill" title="This export contains persisted records for the selected filters">Stored export</span>
                <span className="tiny dim">Generated {formatDateTime(String(report.generatedAt ?? ""))}</span>
              </div>
              <pre className="code" style={{ maxHeight: 560 }}>
                {JSON.stringify(report, null, 2)}
              </pre>
              <div className="tiny dim" style={{ marginTop: 10 }}>
                {truncate(String((report.limitations as string[] | undefined)?.join(" ") ?? ""), 400)}
              </div>
            </Card>
          ) : (
            !reportError && (
              <EmptyState title="No report generated yet">
                Enter an incident ID to assemble its diagnosis, evidence, timeline, notes and recovery records.
              </EmptyState>
            )
          )}
        </div>
      )}
    </>
  );
}
