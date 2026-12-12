import { ExternalLink, RefreshCw, Search, Server } from "lucide-react";
import { useMemo, useState } from "react";
import { Link } from "react-router-dom";

import {
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  ModeBadge,
  PageHeader,
  StatusBadge,
} from "../components/ui";
import { api } from "../lib/api";
import { formatNumber } from "../lib/format";
import { useAsync } from "../lib/useAsync";

const PAGE_SIZE = 12;

export function DevicesPage() {
  const [search, setSearch] = useState("");
  const [kind, setKind] = useState("");
  const [page, setPage] = useState(0);

  const devices = useAsync(
    () => api.devices.list({ search, kind, page, size: PAGE_SIZE }),
    [search, kind, page],
  );

  const { items, total } = useMemo(
    () => ({ items: devices.data?.items ?? [], total: devices.data?.total ?? 0 }),
    [devices.data],
  );
  const pageCount = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <>
      <PageHeader
        title="Devices"
        description="Inventory from the Neo4j topology graph. Declared state is design intent; observed state is only populated by telemetry."
        actions={
          <button className="btn" onClick={devices.reload} type="button">
            <RefreshCw size={14} /> Reload
          </button>
        }
      />

      <Card
        title="Inventory"
        subtitle={`${formatNumber(total)} device${total === 1 ? "" : "s"} declared`}
        actions={
          <div className="row" style={{ gap: 8 }}>
            <div style={{ position: "relative" }}>
              <Search size={14} style={{ position: "absolute", left: 10, top: 10, color: "var(--text-dim)" }} />
              <input
                className="input"
                aria-label="Search devices by name, IP, or ID"
                style={{ paddingLeft: 30, width: 230 }}
                placeholder="Search name, IP, id…"
                value={search}
                onChange={(event) => {
                  setSearch(event.target.value);
                  setPage(0);
                }}
              />
            </div>
            <select
              className="select"
              style={{ width: 150 }}
              value={kind}
              onChange={(event) => {
                setKind(event.target.value);
                setPage(0);
              }}
            >
              <option value="">All kinds</option>
              <option value="ROUTER">Router</option>
              <option value="SWITCH">Switch</option>
              <option value="HOST">Host</option>
              <option value="FIREWALL">Firewall</option>
            </select>
          </div>
        }
        tight
      >
        {devices.loading && items.length === 0 ? (
          <LoadingState label="Reading device inventory…" />
        ) : devices.error ? (
          <div style={{ padding: 16 }}>
            <ErrorState error={devices.error} onRetry={devices.reload} />
          </div>
        ) : items.length === 0 ? (
          <EmptyState title="No devices matched">
            Adjust the search or kind filter. An empty result is not evidence that the lab is empty.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Device</th>
                  <th>Kind</th>
                  <th>Site</th>
                  <th>Management IP</th>
                  <th>Expected</th>
                  <th>Observed</th>
                  <th>Mode</th>
                  <th className="num">Open</th>
                  <th className="num">Ifaces</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {items.map((device) => (
                  <tr key={device.id}>
                    <td>
                      <Link to={`/devices/${device.id}`} className="strong">
                        {device.name}
                      </Link>
                      <div className="tiny dim mono">{device.id}</div>
                    </td>
                    <td>
                      <span className="row" style={{ gap: 6 }}>
                        <Server size={13} className="dim" /> {device.kind}
                      </span>
                    </td>
                    <td>{device.siteName}</td>
                    <td className="mono tiny">{device.managementIp}</td>
                    <td>
                      <StatusBadge status={device.expectedState} />
                    </td>
                    <td>
                      <StatusBadge status={device.observedState} />
                    </td>
                    <td>
                      <ModeBadge mode={device.mode} />
                    </td>
                    <td className="num">{device.openIncidents}</td>
                    <td className="num">{device.interfaceCount}</td>
                    <td>
                      <Link className="btn ghost icon" to={`/devices/${device.id}`} aria-label={`Open ${device.name}`}>
                        <ExternalLink size={14} />
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {total > PAGE_SIZE && (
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
    </>
  );
}
