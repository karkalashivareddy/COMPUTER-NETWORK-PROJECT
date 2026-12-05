import { GitBranch, RefreshCw, ShieldAlert } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { TopologyGraph } from "../components/TopologyGraph";
import {
  Card,
  EmptyState,
  ErrorState,
  Field,
  LoadingState,
  ModeBadge,
  Notice,
  PageHeader,
  StatusBadge,
} from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, titleCase } from "../lib/format";
import { useAsync } from "../lib/useAsync";
import type { BlastRadius, PathView } from "../lib/types";

export function TopologyPage() {
  const topology = useAsync(() => api.topology.all(), []);
  const options = useAsync(() => api.devices.options(), []);
  const [sourceId, setSourceId] = useState("");
  const [targetId, setTargetId] = useState("");
  const [paths, setPaths] = useState<PathView[] | null>(null);
  const [pathError, setPathError] = useState<string | null>(null);
  const [blastId, setBlastId] = useState("");
  const [blast, setBlast] = useState<BlastRadius | null>(null);
  const [blastError, setBlastError] = useState<string | null>(null);

  if (topology.loading && !topology.data) return <LoadingState label="Loading Neo4j topology graph…" />;
  if (topology.error) return <ErrorState error={topology.error} onRetry={topology.reload} />;
  if (!topology.data) return null;

  const data = topology.data;
  const observedUp = data.devices.filter((device) => device.observedState === "UP").length;
  const observedDown = data.devices.filter((device) => device.observedState === "DOWN").length;
  const unknown = data.devices.length - observedUp - observedDown;
  const deviceOptions = options.data ?? data.devices.map((device) => ({ id: device.id, name: device.name }));

  async function findPaths() {
    if (!sourceId || !targetId) {
      setPathError("Select a source and target device.");
      return;
    }
    setPathError(null);
    try {
      setPaths(await api.topology.paths(sourceId, targetId, 5));
    } catch (cause) {
      setPaths(null);
      setPathError(cause instanceof Error ? cause.message : String(cause));
    }
  }

  async function computeBlast() {
    if (!blastId) {
      setBlastError("Select a root device.");
      return;
    }
    setBlastError(null);
    try {
      setBlast(await api.topology.blastRadius(blastId));
    } catch (cause) {
      setBlast(null);
      setBlastError(cause instanceof Error ? cause.message : String(cause));
    }
  }

  return (
    <>
      <PageHeader
        title="Topology"
        description="Declared lab design from Neo4j, overlaid with observed state where telemetry exists. UNKNOWN means no live observation has verified the device — it is not healthy by default."
        actions={
          <>
            <ModeBadge mode={data.mode} />
            <button className="btn" onClick={topology.reload} type="button">
              <RefreshCw size={14} /> Reload
            </button>
          </>
        }
      />

      <div className="grid grid-4">
        <div className="stat">
          <div className="stat-label">Declared devices</div>
          <div className="stat-value">{data.devices.length}</div>
          <div className="stat-foot">{data.links.length} links · {data.services.length} services</div>
        </div>
        <div className="stat">
          <div className="stat-label">Observed up</div>
          <div className="stat-value" style={{ color: "var(--good)" }}>{observedUp}</div>
          <div className="stat-foot">Backed by telemetry state</div>
        </div>
        <div className="stat bad">
          <div className="stat-label">Observed down</div>
          <div className="stat-value">{observedDown}</div>
          <div className="stat-foot">Requires incident review</div>
        </div>
        <div className="stat warn">
          <div className="stat-label">Never observed</div>
          <div className="stat-value">{unknown}</div>
          <div className="stat-foot">State remains UNKNOWN</div>
        </div>
      </div>

      <Notice tone="info" title="State semantics">
        {data.stateSemantics} Source: <span className="mono">{data.source}</span> · Generated {formatDateTime(data.generatedAt)}.
      </Notice>

      <Card
        title="Topology graph"
        subtitle="Node colour reflects observed state; ring colour reflects device kind when no observation exists."
        actions={<span className="tiny dim">Click any node to open device detail</span>}
      >
        <TopologyGraph devices={data.devices} links={data.links} />
      </Card>

      <div className="grid grid-2">
        <Card title="Path analysis" subtitle="Bounded shortest paths derived from the graph">
          <div className="grid grid-2">
            <Field label="Source device">
              <select className="select" value={sourceId} onChange={(event) => setSourceId(event.target.value)}>
                <option value="">Select source…</option>
                {deviceOptions.map((device) => (
                  <option key={device.id} value={device.id}>
                    {device.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Target device">
              <select className="select" value={targetId} onChange={(event) => setTargetId(event.target.value)}>
                <option value="">Select target…</option>
                {deviceOptions.map((device) => (
                  <option key={device.id} value={device.id}>
                    {device.name}
                  </option>
                ))}
              </select>
            </Field>
          </div>
          <div className="row" style={{ marginTop: 12 }}>
            <button className="btn primary" onClick={() => void findPaths()} type="button">
              <GitBranch size={14} /> Find paths
            </button>
          </div>
          {pathError && (
            <div className="notice bad" style={{ marginTop: 12 }}>
              {pathError}
            </div>
          )}
          <div style={{ marginTop: 14 }}>
            {paths === null ? (
              <EmptyState title="No path computed yet">Choose two devices to query the graph.</EmptyState>
            ) : paths.length === 0 ? (
              <EmptyState title="No path exists">
                The graph returned no route between these devices. Reachability is not assumed.
              </EmptyState>
            ) : (
              <div className="stack">
                {paths.map((path, index) => (
                  <div key={`${path.sourceId}-${path.targetId}-${index}`} className="card" style={{ boxShadow: "none" }}>
                    <div className="card-body" style={{ padding: 12 }}>
                      <div className="row between">
                        <span className="small strong">Path {index + 1}</span>
                        <StatusBadge status={path.stateAssessment} />
                      </div>
                      <div className="mono small" style={{ marginTop: 8, color: "var(--text-muted)" }}>
                        {path.deviceIds.join(" → ")}
                      </div>
                      <div className="tiny dim" style={{ marginTop: 6 }}>
                        {path.hopCount} hops · {path.semantics}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </Card>

        <Card title="Blast radius" subtitle="Graph-derived dependency impact for one root device">
          <Field label="Root device">
            <select className="select" value={blastId} onChange={(event) => setBlastId(event.target.value)}>
              <option value="">Select device…</option>
              {deviceOptions.map((device) => (
                <option key={device.id} value={device.id}>
                  {device.name}
                </option>
              ))}
            </select>
          </Field>
          <div className="row" style={{ marginTop: 12 }}>
            <button className="btn primary" onClick={() => void computeBlast()} type="button">
              <ShieldAlert size={14} /> Compute impact
            </button>
          </div>
          {blastError && (
            <div className="notice bad" style={{ marginTop: 12 }}>
              {blastError}
            </div>
          )}
          <div style={{ marginTop: 14 }}>
            {!blast ? (
              <EmptyState title="No impact computed yet">Select a device to inspect downstream dependency impact.</EmptyState>
            ) : (
              <div className="stack">
                <dl className="kv">
                  <dt>Affected devices</dt>
                  <dd className="mono">{blast.affectedDevices.length}</dd>
                  <dt>Affected services</dt>
                  <dd className="mono">{blast.affectedServices.length}</dd>
                  <dt>Alternate paths</dt>
                  <dd className="mono">{blast.availableAlternatePaths}</dd>
                </dl>
                {blast.affectedDevices.length > 0 && (
                  <div>
                    <div className="tiny dim">Devices</div>
                    <div className="row" style={{ gap: 5, marginTop: 5 }}>
                      {blast.affectedDevices.map((device) => (
                        <span className="pill" key={device}>
                          {device}
                        </span>
                      ))}
                    </div>
                  </div>
                )}
                {blast.affectedServices.length > 0 && (
                  <div>
                    <div className="tiny dim">Services</div>
                    <div className="row" style={{ gap: 5, marginTop: 5 }}>
                      {blast.affectedServices.map((service) => (
                        <span className="pill" key={service}>
                          {service}
                        </span>
                      ))}
                    </div>
                  </div>
                )}
                <p className="tiny dim">{blast.semantics}</p>
              </div>
            )}
          </div>
        </Card>
      </div>

      <Card title="Services" subtitle="Declared service inventory and observed state" tight>
        {data.services.length === 0 ? (
          <EmptyState title="No services declared" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Service</th>
                  <th>Kind</th>
                  <th>Port</th>
                  <th>Device</th>
                  <th>Critical</th>
                  <th>Expected</th>
                  <th>Observed</th>
                  <th>Mode</th>
                </tr>
              </thead>
              <tbody>
                {data.services.map((service) => (
                  <tr key={service.id}>
                    <td className="strong">{service.name}</td>
                    <td>{titleCase(service.kind)}</td>
                    <td className="mono">{service.port}</td>
                    <td>
                      <Link className="mono" to={`/devices/${service.deviceId}`}>
                        {service.deviceId}
                      </Link>
                    </td>
                    <td>{service.critical ? "Yes" : "No"}</td>
                    <td>
                      <StatusBadge status={service.expectedState} />
                    </td>
                    <td>
                      <StatusBadge status={service.observedState} />
                    </td>
                    <td>
                      <ModeBadge mode={service.mode} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </>
  );
}
