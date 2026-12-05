import { Radio, RefreshCw, Trash2 } from "lucide-react";

import { Card, EmptyState, ErrorState, LoadingState, PageHeader, StatusBadge } from "../components/ui";
import { useStream } from "../context/StreamContext";
import { api } from "../lib/api";
import { formatDateTime, relativeTime } from "../lib/format";
import { useAsync, useInterval } from "../lib/useAsync";

export function StreamPage() {
  const stream = useStream();
  const status = useAsync(() => api.stream.status(), []);
  useInterval(status.reload, 15_000);

  return (
    <>
      <PageHeader
        title="Live event stream"
        description="Server-sent events from the authenticated backend. The connection state is shown exactly as observed; a disconnected client is never presented as live."
        actions={
          <>
            <StatusBadge status={stream.state === "CONNECTED" ? "UP" : stream.state} label={stream.state} />
            <button className="btn" onClick={status.reload} type="button">
              <RefreshCw size={14} /> Refresh server status
            </button>
          </>
        }
      />

      <div className="grid grid-3">
        <div className="stat">
          <div className="stat-label">Client state</div>
          <div className="stat-value" style={{ fontSize: 22 }}>
            {stream.state}
          </div>
          <div className="stat-foot">
            Last event {stream.lastEventAt ? relativeTime(stream.lastEventAt) : "—"}
          </div>
        </div>
        <div className="stat blue">
          <div className="stat-label">Server active clients</div>
          <div className="stat-value">{status.data?.activeClients ?? "—"}</div>
          <div className="stat-foot">Counted by the backend at this request</div>
        </div>
        <div className="stat violet">
          <div className="stat-label">Bounded replay</div>
          <div className="stat-value">{status.data?.boundedReplay ?? "—"}</div>
          <div className="stat-foot">Heartbeat every {status.data?.heartbeatSeconds ?? "—"}s</div>
        </div>
      </div>

      {stream.state === "UNAVAILABLE" && (
        <div className="notice bad">
          The stream connection closed. No events are being received. Reconnect by reloading after confirming the
          backend and session are healthy.
        </div>
      )}

      <Card
        title="Received events"
        subtitle="Newest first · bounded to 200 items in the browser"
        actions={
          stream.events.length > 0 && (
            <button className="btn ghost small" onClick={stream.clear} type="button">
              <Trash2 size={13} /> Clear
            </button>
          )
        }
        tight
      >
        {status.loading && !status.data ? (
          <LoadingState label="Reading stream status…" />
        ) : status.error ? (
          <div style={{ padding: 16 }}>
            <ErrorState error={status.error} onRetry={status.reload} />
          </div>
        ) : stream.events.length === 0 ? (
          <EmptyState title="No events received in this session">
            <span className="row" style={{ justifyContent: "center", gap: 6 }}>
              <Radio size={13} /> {status.data?.note ?? "Waiting for server-sent events."}
            </span>
          </EmptyState>
        ) : (
          <div className="feed">
            {stream.events.map((event) => (
              <div className="feed-item" key={`${event.id}-${event.receivedAt}`}>
                <span className="feed-time" title={formatDateTime(event.receivedAt)}>
                  {relativeTime(event.receivedAt)}
                </span>
                <div style={{ minWidth: 0 }}>
                  <div className="small strong mono">{event.type}</div>
                  <div className="tiny dim mono" style={{ overflowWrap: "anywhere", marginTop: 3 }}>
                    {JSON.stringify(event.data)}
                  </div>
                </div>
                <span className="tiny dim mono">#{event.id}</span>
              </div>
            ))}
          </div>
        )}
      </Card>
    </>
  );
}
