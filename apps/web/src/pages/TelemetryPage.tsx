import { Activity, Radio, RefreshCw, Search } from "lucide-react";
import { useState } from "react";

import { EventRateChart, MetricSeriesChart, SeverityBars } from "../components/charts";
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
import { useAsync, useInterval } from "../lib/useAsync";
import type { MetricRow } from "../lib/types";

type Tab = "events" | "metrics" | "probes" | "predictions";

const SEVERITY_COLORS: Record<string, string> = {
  CRITICAL: "var(--severity-critical)",
  HIGH: "var(--severity-high)",
  MEDIUM: "var(--severity-medium)",
  LOW: "var(--severity-low)",
  INFO: "var(--severity-info)",
};

export function TelemetryPage() {
  const [tab, setTab] = useState<Tab>("events");
  const [severity, setSeverity] = useState("");
  const [mode, setMode] = useState("");
  const [search, setSearch] = useState("");
  const [metric, setMetric] = useState<MetricRow | null>(null);

  const summary = useAsync(() => api.telemetry.summary(60), []);
  const rate = useAsync(() => api.telemetry.rate(180), []);
  const events = useAsync(
    () => api.telemetry.events({ severity, mode, search, limit: 200 }),
    [severity, mode, search],
  );
  const metrics = useAsync(() => api.telemetry.metrics(180), []);
  const probes = useAsync(() => api.telemetry.probes(undefined, 200), []);
  const predictions = useAsync(() => api.telemetry.predictions(100), []);
  const series = useAsync(
    () => (metric ? api.telemetry.series(metric.metric, 180) : Promise.resolve([])),
    [metric?.metric],
  );

  useInterval(() => {
    summary.reload();
    rate.reload();
    if (tab === "events") events.reload();
    if (tab === "probes") probes.reload();
  }, 20_000);

  const summaryData = summary.data ?? {};
  const severityData = Object.entries(SEVERITY_COLORS).map(([label, color]) => ({
    label,
    color,
    value: Array.isArray(summaryData.bySeverity)
      ? Number(
          (summaryData.bySeverity as { severity: string; count: number }[]).find(
            (entry) => entry.severity?.toUpperCase() === label,
          )?.count ?? 0,
        )
      : 0,
  }));

  return (
    <>
      <PageHeader
        title="Telemetry"
        description="Normalized events, metrics and probe observations stored in ClickHouse. Each record states its operating mode. Stored replay is not a live observation."
        actions={
          <button
            className="btn"
            type="button"
            onClick={() => {
              summary.reload();
              rate.reload();
              events.reload();
              metrics.reload();
              probes.reload();
              predictions.reload();
            }}
          >
            <RefreshCw size={14} /> Refresh all
          </button>
        }
      />

      {summary.error && <Notice tone="bad">Telemetry summary unavailable: {summary.error.message}</Notice>}

      <div className="grid grid-4">
        <StatCard
          label="Events · 60 min"
          value={formatNumber(Number(summaryData.total ?? 0))}
          foot="Stored, normalized observations"
          tone="blue"
        />
        <StatCard
          label="Errors · 60 min"
          value={formatNumber(Number(summaryData.errors ?? 0))}
          foot={`${formatNumber(Number(summaryData.warnings ?? 0))} warnings`}
          tone="bad"
        />
        <StatCard
          label="Affected devices"
          value={formatNumber(Number(summaryData.affectedDevices ?? 0))}
          foot="Distinct device IDs in window"
          tone="warn"
        />
        <StatCard
          label="Operating modes"
          value={
            <span className="row" style={{ gap: 5 }}>
              {(Array.isArray(summaryData.modes) && summaryData.modes.length > 0
                ? (summaryData.modes as string[])
                : ["UNAVAILABLE"]
              ).map((entry) => (
                <ModeBadge key={entry} mode={entry} />
              ))}
            </span>
          }
          foot="Provenance of stored observations"
          tone="violet"
        />
      </div>

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.6fr) minmax(0, 1fr)" }}>
        <Card title="Event rate" subtitle="Three-hour stored buckets">
          {rate.loading ? <LoadingState /> : rate.error ? <ErrorState error={rate.error} onRetry={rate.reload} /> : <EventRateChart data={rate.data ?? []} />}
        </Card>
        <Card title="Severity distribution" subtitle="Current 60-minute window">
          <SeverityBars data={severityData} />
        </Card>
      </div>

      <div className="row between">
        <Tabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { id: "events", label: `Events` },
            { id: "metrics", label: "Metrics" },
            { id: "probes", label: "Probes" },
            { id: "predictions", label: "Predictions" },
          ]}
        />
        <span className="tiny dim">
          Latest observation: {formatDateTime((summaryData.latestObservation as string) ?? null)}
        </span>
      </div>

      {tab === "events" && (
        <Card
          title="Normalized events"
          subtitle="Filters are applied server-side; no client-side fabrication"
          tight
          actions={
            <div className="row" style={{ gap: 8 }}>
              <div style={{ position: "relative" }}>
                <Search size={14} style={{ position: "absolute", left: 10, top: 10, color: "var(--text-dim)" }} />
                <input
                  className="input"
                  aria-label="Search telemetry messages"
                  style={{ paddingLeft: 30, width: 220 }}
                  placeholder="Search message…"
                  value={search}
                  onChange={(event) => setSearch(event.target.value)}
                />
              </div>
              <select className="select" style={{ width: 130 }} value={severity} onChange={(e) => setSeverity(e.target.value)}>
                <option value="">All severities</option>
                <option value="CRITICAL">Critical</option>
                <option value="HIGH">High</option>
                <option value="MEDIUM">Medium</option>
                <option value="LOW">Low</option>
                <option value="INFO">Info</option>
              </select>
              <select className="select" style={{ width: 130 }} value={mode} onChange={(e) => setMode(e.target.value)}>
                <option value="">All modes</option>
                <option value="LIVE">Live</option>
                <option value="REPLAY">Replay</option>
                <option value="SIMULATED">Simulated</option>
                <option value="OFFLINE">Offline</option>
              </select>
            </div>
          }
        >
          {events.loading && !events.data ? (
            <LoadingState label="Querying ClickHouse…" />
          ) : events.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={events.error} onRetry={events.reload} />
            </div>
          ) : (events.data?.items.length ?? 0) === 0 ? (
            <EmptyState title="No events matched">
              An empty window means no matching stored observations. It is not evidence of network health.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Observed</th>
                    <th>Device</th>
                    <th>Type</th>
                    <th>Severity</th>
                    <th>Mode</th>
                    <th>Message</th>
                    <th>Experiment</th>
                  </tr>
                </thead>
                <tbody>
                  {events.data?.items.map((event) => (
                    <tr key={event.eventId}>
                      <td className="mono tiny">{formatDateTime(event.observedAt)}</td>
                      <td className="mono tiny">{event.deviceId || "—"}</td>
                      <td className="mono tiny">{event.eventType}</td>
                      <td>
                        <SeverityBadge severity={event.severity} />
                      </td>
                      <td>
                        <ModeBadge mode={event.mode} />
                      </td>
                      <td title={event.message}>{truncate(event.message, 110)}</td>
                      <td className="mono tiny">{event.experimentId || "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <div className="row between" style={{ padding: "8px 16px", borderTop: "1px solid var(--border)" }}>
            <span className="tiny dim">
              Showing {events.data?.items.length ?? 0} of {formatNumber(events.data?.total ?? 0)} matched
            </span>
            <span className="tiny dim">Source: ClickHouse netsentinel.normalized_events</span>
          </div>
        </Card>
      )}

      {tab === "metrics" && (
        <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1fr) minmax(0, 1.2fr)" }}>
          <Card title="Metric summary" subtitle="Three-hour aggregates by metric and device" tight>
            {metrics.loading ? (
              <LoadingState />
            ) : metrics.error ? (
              <div style={{ padding: 16 }}>
                <ErrorState error={metrics.error} onRetry={metrics.reload} />
              </div>
            ) : (metrics.data?.length ?? 0) === 0 ? (
              <EmptyState title="No metric samples stored">
                Ingest measurements or run the offline replay to populate this view.
              </EmptyState>
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Metric</th>
                      <th>Device</th>
                      <th className="num">Avg</th>
                      <th className="num">Max</th>
                      <th className="num">Samples</th>
                    </tr>
                  </thead>
                  <tbody>
                    {metrics.data?.map((row, index) => (
                      <tr
                        key={`${row.metric}-${row.deviceId}-${index}`}
                        className="clickable"
                        onClick={() => setMetric(row)}
                        style={{ background: metric?.metric === row.metric && metric?.deviceId === row.deviceId ? "rgba(94,234,212,0.06)" : undefined }}
                      >
                        <td className="mono">{row.metric}</td>
                        <td className="mono tiny">{row.deviceId || "—"}</td>
                        <td className="num mono tiny">{formatNumber(row.average, 2)}</td>
                        <td className="num mono tiny">{formatNumber(row.maximum, 2)}</td>
                        <td className="num mono tiny">{row.samples}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
          <Card
            title={metric ? `${metric.metric} series` : "Metric series"}
            subtitle={metric ? `No fabricated points — stored samples for ${metric.deviceId || "all devices"}` : "Select a metric row"}
            actions={metric && <span className="pill mono">{metric.unit}</span>}
          >
            {!metric ? (
              <EmptyState title="No metric selected">Choose a row to plot its stored series.</EmptyState>
            ) : series.loading ? (
              <LoadingState />
            ) : series.error ? (
              <ErrorState error={series.error} onRetry={series.reload} />
            ) : (
              <MetricSeriesChart data={series.data ?? []} metric={metric.metric} unit={metric.unit} />
            )}
          </Card>
        </div>
      )}

      {tab === "probes" && (
        <Card title="Probe observations" subtitle="Independent reachability evidence used for recovery verification" tight>
          {probes.loading && !probes.data ? (
            <LoadingState />
          ) : probes.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={probes.error} onRetry={probes.reload} />
            </div>
          ) : (probes.data?.length ?? 0) === 0 ? (
            <EmptyState title="No probe observations">
              No probe evidence exists. Recovery verification will remain UNAVAILABLE until probes are recorded.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Observed</th>
                    <th>Type</th>
                    <th>Source</th>
                    <th>Target</th>
                    <th>Result</th>
                    <th className="num">Latency</th>
                    <th className="num">Loss</th>
                    <th>Mode</th>
                  </tr>
                </thead>
                <tbody>
                  {probes.data?.map((probe) => (
                    <tr key={probe.observationId}>
                      <td className="mono tiny">{formatDateTime(probe.observedAt)}</td>
                      <td className="mono tiny">{probe.probeType}</td>
                      <td className="mono tiny">{probe.sourceId}</td>
                      <td className="mono tiny">{probe.target}</td>
                      <td>
                        <StatusBadge status={probe.success ? "SUCCESS" : "FAILED"} />
                      </td>
                      <td className="num mono tiny">{formatNumber(probe.latencyMs, 2)} ms</td>
                      <td className="num mono tiny">{formatNumber(probe.lossPct, 1)}%</td>
                      <td>
                        <ModeBadge mode={probe.mode} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "predictions" && (
        <Card title="Stored predictions" subtitle="Persisted diagnosis outputs; scores are heuristic, not calibrated probabilities" tight>
          {predictions.loading ? (
            <LoadingState />
          ) : predictions.error ? (
            <div style={{ padding: 16 }}>
              <ErrorState error={predictions.error} onRetry={predictions.reload} />
            </div>
          ) : (predictions.data?.length ?? 0) === 0 ? (
            <EmptyState title="No predictions stored">Run a diagnosis to persist an explainable prediction.</EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Created</th>
                    <th>Class</th>
                    <th className="num">Confidence</th>
                    <th>Model</th>
                    <th>Fusion</th>
                    <th>Incident</th>
                    <th>Mode</th>
                  </tr>
                </thead>
                <tbody>
                  {predictions.data?.map((row) => (
                    <tr key={row.predictionId}>
                      <td className="mono tiny">{formatDateTime(row.createdAt)}</td>
                      <td className="mono">{row.predictedClass}</td>
                      <td className="num mono tiny">{formatNumber(row.confidence, 3)}</td>
                      <td className="mono tiny">{row.modelVersion}</td>
                      <td className="tiny">{row.fusionMethod}</td>
                      <td className="mono tiny">{row.incidentId || "—"}</td>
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
      )}

      <div className="page-foot">
        <span className="row" style={{ gap: 6 }}>
          <Activity size={12} /> Auto-refresh: summary/rate/events/probes every 20s
        </span>
        <span className="row" style={{ gap: 6 }}>
          <Radio size={12} /> Live stream status is shown in the header
        </span>
      </div>
    </>
  );
}
