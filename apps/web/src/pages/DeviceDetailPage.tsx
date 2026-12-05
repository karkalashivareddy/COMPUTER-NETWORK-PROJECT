import { ArrowLeft, FileCode2, GitCompare, RefreshCw, Route } from "lucide-react";
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import {
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  ModeBadge,
  Notice,
  StatusBadge,
  Tabs,
} from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, relativeTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";
import type { ConfigDiff } from "../lib/types";

type Tab = "overview" | "interfaces" | "routing" | "config" | "path";

export function DeviceDetailPage() {
  const { id = "" } = useParams();
  const [tab, setTab] = useState<Tab>("overview");
  const detail = useAsync(() => api.devices.detail(id), [id]);
  const [leftConfig, setLeftConfig] = useState("");
  const [rightConfig, setRightConfig] = useState("");
  const [diff, setDiff] = useState<ConfigDiff | null>(null);
  const [diffError, setDiffError] = useState<string | null>(null);
  const [target, setTarget] = useState("");
  const [paths, setPaths] = useState<Awaited<ReturnType<typeof api.devices.path>> | null>(null);
  const [pathError, setPathError] = useState<string | null>(null);
  const options = useAsync(() => api.devices.options(), []);

  if (detail.loading && !detail.data) return <LoadingState label="Loading device from Neo4j…" />;
  if (detail.error) {
    return (
      <div className="stack">
        <Link to="/devices" className="back-link">
          <ArrowLeft size={13} /> Back to devices
        </Link>
        <ErrorState error={detail.error} onRetry={detail.reload} />
      </div>
    );
  }
  if (!detail.data) return null;

  const device = detail.data.device;

  async function runDiff() {
    if (!leftConfig || !rightConfig || leftConfig === rightConfig) {
      setDiffError("Choose two different configuration snapshots.");
      return;
    }
    setDiffError(null);
    try {
      setDiff(await api.devices.diff(leftConfig, rightConfig));
    } catch (cause) {
      setDiff(null);
      setDiffError(cause instanceof Error ? cause.message : String(cause));
    }
  }

  async function runPath() {
    if (!target) {
      setPathError("Select a target device.");
      return;
    }
    setPathError(null);
    try {
      setPaths(await api.devices.path(id, target, 5));
    } catch (cause) {
      setPaths(null);
      setPathError(cause instanceof Error ? cause.message : String(cause));
    }
  }

  return (
    <>
      <div>
        <Link to="/devices" className="back-link">
          <ArrowLeft size={13} /> Back to devices
        </Link>
        <div className="detail-head">
          <div style={{ flex: 1, minWidth: 260 }}>
            <h2>{device.name}</h2>
            <div className="row" style={{ gap: 7, marginTop: 8 }}>
              <span className="pill">{device.kind}</span>
              <span className="pill mono">{device.managementIp}</span>
              <span className="pill">{device.siteName}</span>
              <ModeBadge mode={device.mode} />
              <StatusBadge status={device.observedState} label={`Observed: ${device.observedState}`} />
            </div>
            <p className="tiny dim" style={{ marginTop: 8 }}>
              {device.vendor} {device.model} · state source {device.stateSource} · updated{" "}
              {device.updatedAt ? relativeTime(device.updatedAt) : "never"}
            </p>
          </div>
          <div className="row">
            <button className="btn" onClick={detail.reload} type="button">
              <RefreshCw size={14} /> Reload
            </button>
          </div>
        </div>
      </div>

      {detail.data.warnings.map((warning) => (
        <Notice key={warning} tone="warn">
          {warning}
        </Notice>
      ))}

      <div className="row between">
        <Tabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { id: "overview", label: "Overview" },
            { id: "interfaces", label: `Interfaces (${device.interfaces.length})` },
            { id: "routing", label: `Routing (${device.routes.length})` },
            { id: "config", label: `Configurations (${device.configurations.length})` },
            { id: "path", label: "Path analysis" },
          ]}
        />
        <span className="tiny dim">Source: {detail.data.source}</span>
      </div>

      {tab === "overview" && (
        <div className="grid grid-2">
          <Card title="Device facts" subtitle="Stored Neo4j properties">
            <dl className="kv">
              <dt>ID</dt>
              <dd className="mono">{device.id}</dd>
              <dt>Kind</dt>
              <dd>{device.kind}</dd>
              <dt>Site</dt>
              <dd>
                {device.siteName} <span className="dim mono tiny">({device.siteId})</span>
              </dd>
              <dt>Management IP</dt>
              <dd className="mono">{device.managementIp}</dd>
              <dt>Expected state</dt>
              <dd>
                <StatusBadge status={device.expectedState} />
              </dd>
              <dt>Observed state</dt>
              <dd>
                <StatusBadge status={device.observedState} />
              </dd>
              <dt>State source</dt>
              <dd className="mono tiny">{device.stateSource}</dd>
              <dt>Operating mode</dt>
              <dd>
                <ModeBadge mode={device.mode} />
              </dd>
            </dl>
          </Card>

          <Card title="Connected links" subtitle="Graph edges touching this device" tight>
            {device.links.length === 0 ? (
              <EmptyState title="No links declared" />
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Link</th>
                      <th>Peer</th>
                      <th>Capacity</th>
                      <th>Observed</th>
                    </tr>
                  </thead>
                  <tbody>
                    {device.links.map((link) => {
                      const peer = link.source === device.id ? link.target : link.source;
                      return (
                        <tr key={link.id}>
                          <td className="mono tiny">{link.name || link.id}</td>
                          <td>
                            <Link to={`/devices/${peer}`} className="mono small">
                              {peer}
                            </Link>
                          </td>
                          <td className="mono tiny">{link.capacityMbps} Mbps</td>
                          <td>
                            <StatusBadge status={link.observedState} />
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          <Card title="Services on this device" subtitle="Declared service endpoints">
            {device.services.length === 0 ? (
              <EmptyState title="No services mapped" />
            ) : (
              <div className="row" style={{ gap: 8 }}>
                {device.services.map((service) => (
                  <div
                    key={service.id}
                    className="card"
                    style={{ boxShadow: "none", padding: 10, minWidth: 150 }}
                  >
                    <div className="small strong">{service.name}</div>
                    <div className="tiny dim mono">
                      {service.kind}:{service.port}
                    </div>
                    <div className="row" style={{ gap: 5, marginTop: 6 }}>
                      <StatusBadge status={service.observedState} />
                      {service.critical && <span className="pill sev-high">Critical</span>}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>

          <Card title="Related incidents" subtitle="Incident nodes connected to this device">
            {detail.data.incidents.length === 0 ? (
              <EmptyState title="No incidents linked" />
            ) : (
              <div className="stack">
                {detail.data.incidents.map((incident, index) => {
                  const record = incident as Record<string, unknown>;
                  return (
                    <div key={String(record.id ?? index)} className="row between">
                      <div>
                        <div className="small strong">{String(record.title ?? record.id ?? "Incident")}</div>
                        <div className="tiny dim mono">{String(record.id ?? "")}</div>
                      </div>
                      <Link className="btn small" to={`/incidents/${String(record.id ?? "")}`}>
                        Open
                      </Link>
                    </div>
                  );
                })}
              </div>
            )}
          </Card>
        </div>
      )}

      {tab === "interfaces" && (
        <Card title="Interfaces" subtitle="Admin intent versus observed operational state" tight>
          {device.interfaces.length === 0 ? (
            <EmptyState title="No interfaces declared" />
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Interface</th>
                    <th>IPv4</th>
                    <th>ifIndex</th>
                    <th>Admin</th>
                    <th>Expected oper</th>
                    <th>Observed oper</th>
                    <th>Source</th>
                    <th className="num">Speed</th>
                  </tr>
                </thead>
                <tbody>
                  {device.interfaces.map((iface) => (
                    <tr key={iface.id}>
                      <td className="mono strong">{iface.name}</td>
                      <td className="mono tiny">{iface.ipv4 || "—"}</td>
                      <td className="mono tiny">{iface.ifIndex}</td>
                      <td>
                        <StatusBadge status={iface.adminState} />
                      </td>
                      <td>
                        <StatusBadge status={iface.expectedOperState} />
                      </td>
                      <td>
                        <StatusBadge status={iface.observedOperState} />
                      </td>
                      <td className="mono tiny">{iface.stateSource}</td>
                      <td className="num mono tiny">{iface.speedMbps ? `${iface.speedMbps} Mbps` : "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {tab === "routing" && (
        <div className="grid grid-2">
          <Card title="Routes" subtitle="Declared routing table entries" tight>
            {device.routes.length === 0 ? (
              <EmptyState title="No routes declared" />
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Prefix</th>
                      <th>Next hop</th>
                      <th>Protocol</th>
                      <th>Mode</th>
                    </tr>
                  </thead>
                  <tbody>
                    {device.routes.map((route) => (
                      <tr key={route.id}>
                        <td className="mono">{route.prefix}</td>
                        <td className="mono tiny">{route.nextHop}</td>
                        <td>{route.protocol}</td>
                        <td>
                          <ModeBadge mode={route.mode} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
          <Card title="Routing peers" subtitle="Protocol adjacencies and observed state" tight>
            {device.peers.length === 0 ? (
              <EmptyState title="No peers declared" />
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Protocol</th>
                      <th>Area</th>
                      <th>Expected</th>
                      <th>Observed</th>
                      <th>Mode</th>
                    </tr>
                  </thead>
                  <tbody>
                    {device.peers.map((peer) => (
                      <tr key={peer.id}>
                        <td>{peer.protocol}</td>
                        <td className="mono tiny">{peer.area || "—"}</td>
                        <td>
                          <StatusBadge status={peer.expectedState} />
                        </td>
                        <td>
                          <StatusBadge status={peer.observedState} />
                        </td>
                        <td>
                          <ModeBadge mode={peer.mode} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
        </div>
      )}

      {tab === "config" && (
        <div className="stack">
          <Card
            title="Configuration snapshots"
            subtitle="Stored snapshots are redacted before persisting; raw secrets are never returned."
            actions={
              <div className="row" style={{ gap: 8 }}>
                <select className="select" style={{ width: 180 }} value={leftConfig} onChange={(e) => setLeftConfig(e.target.value)}>
                  <option value="">Left snapshot…</option>
                  {device.configurations.map((config) => (
                    <option key={config.id} value={config.id}>
                      {config.version}
                    </option>
                  ))}
                </select>
                <select className="select" style={{ width: 180 }} value={rightConfig} onChange={(e) => setRightConfig(e.target.value)}>
                  <option value="">Right snapshot…</option>
                  {device.configurations.map((config) => (
                    <option key={config.id} value={config.id}>
                      {config.version}
                    </option>
                  ))}
                </select>
                <button className="btn" onClick={() => void runDiff()} type="button">
                  <GitCompare size={14} /> Diff
                </button>
              </div>
            }
          >
            {device.configurations.length === 0 ? (
              <EmptyState title="No configuration snapshots stored">
                Snapshots are created by the ingestion/replay workflow, not by the browser.
              </EmptyState>
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Version</th>
                      <th>Captured</th>
                      <th>Redacted</th>
                      <th>SHA-256</th>
                      <th />
                    </tr>
                  </thead>
                  <tbody>
                    {device.configurations.map((config) => (
                      <tr key={config.id}>
                        <td className="strong">{config.version}</td>
                        <td className="mono tiny">{formatDateTime(config.capturedAt)}</td>
                        <td>{config.redacted ? "Yes" : "No"}</td>
                        <td className="mono tiny" title={config.sha256}>
                          {config.sha256.slice(0, 16)}…
                        </td>
                        <td>
                          <button
                            className="btn ghost small"
                            type="button"
                            onClick={() => {
                              setLeftConfig(config.id);
                              setRightConfig("");
                            }}
                          >
                            <FileCode2 size={13} /> Select
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {diffError && (
              <div className="notice bad" style={{ marginTop: 12 }}>
                {diffError}
              </div>
            )}
          </Card>

          {diff && (
            <Card title={`Diff: ${diff.leftId} → ${diff.rightId}`} subtitle={diff.note}>
              <pre className="code">
                {diff.lines.map((line, index) => (
                  <span key={index} className={`diff-line ${line.kind.toLowerCase()}`}>
                    {line.kind === "ADD" ? "+ " : line.kind === "REMOVE" ? "- " : "  "}
                    {line.text}
                    {"\n"}
                  </span>
                ))}
              </pre>
            </Card>
          )}

          {leftConfig && (
            <Card
              title="Selected snapshot content"
              subtitle="Redacted configuration text as stored"
              actions={
                <button className="btn small" type="button" onClick={() => setLeftConfig("")}>
                  Clear
                </button>
              }
            >
              <SnapshotView configId={leftConfig} />
            </Card>
          )}
        </div>
      )}

      {tab === "path" && (
        <Card title="Path from this device" subtitle="Bounded graph search from the current device">
          <div className="row" style={{ gap: 10 }}>
            <select className="select" style={{ width: 260 }} value={target} onChange={(e) => setTarget(e.target.value)}>
              <option value="">Select target device…</option>
              {(options.data ?? []).filter((option) => option.id !== device.id).map((option) => (
                <option key={option.id} value={option.id}>
                  {option.name}
                </option>
              ))}
            </select>
            <button className="btn primary" type="button" onClick={() => void runPath()}>
              <Route size={14} /> Find path
            </button>
          </div>
          {pathError && (
            <div className="notice bad" style={{ marginTop: 12 }}>
              {pathError}
            </div>
          )}
          <div style={{ marginTop: 14 }}>
            {paths === null ? (
              <EmptyState title="No path computed" />
            ) : paths.length === 0 ? (
              <EmptyState title="No route found">The graph did not return a path. Reachability is not inferred.</EmptyState>
            ) : (
              <div className="stack">
                {paths.map((path, index) => (
                  <div key={index} className="card" style={{ boxShadow: "none" }}>
                    <div className="card-body" style={{ padding: 12 }}>
                      <div className="row between">
                        <span className="small strong">Path {index + 1}</span>
                        <StatusBadge status={path.stateAssessment} />
                      </div>
                      <div className="mono small" style={{ marginTop: 6 }}>
                        {path.deviceIds.join(" → ")}
                      </div>
                      <div className="tiny dim" style={{ marginTop: 4 }}>
                        {path.hopCount} hops · {path.semantics}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </Card>
      )}
    </>
  );
}

function SnapshotView({ configId }: { configId: string }) {
  const config = useAsync(() => api.devices.configuration(configId), [configId]);
  if (config.loading) return <LoadingState label="Reading snapshot…" />;
  if (config.error) return <ErrorState error={config.error} onRetry={config.reload} />;
  if (!config.data) return null;
  return (
    <>
      <div className="row" style={{ gap: 8, marginBottom: 10 }}>
        <span className="pill mono">{config.data.version}</span>
        <span className="tiny dim">Captured {formatDateTime(config.data.capturedAt)}</span>
        {config.data.redacted && <span className="pill mode-offline">Redacted</span>}
      </div>
      <pre className="code">{config.data.content || "Snapshot content is empty."}</pre>
    </>
  );
}
