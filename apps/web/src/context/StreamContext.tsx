import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";

import { useAuth } from "./AuthContext";

export interface StreamEvent {
  id: string;
  type: string;
  receivedAt: string;
  data: Record<string, unknown>;
}

export type StreamState = "IDLE" | "CONNECTING" | "CONNECTED" | "RECONNECTING" | "UNAVAILABLE";

interface StreamContextValue {
  state: StreamState;
  events: StreamEvent[];
  lastEventAt: string | null;
  resyncReason: string | null;
  error: string | null;
  clear: () => void;
}

const StreamContext = createContext<StreamContextValue | null>(null);

const MAX_EVENTS = 200;

export function StreamProvider({ children }: { children: ReactNode }) {
  const { session } = useAuth();
  const [state, setState] = useState<StreamState>("IDLE");
  const [events, setEvents] = useState<StreamEvent[]>([]);
  const [lastEventAt, setLastEventAt] = useState<string | null>(null);
  const [resyncReason, setResyncReason] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const sourceRef = useRef<EventSource | null>(null);
  const counter = useRef(0);

  useEffect(() => {
    if (!session?.authenticated) {
      sourceRef.current?.close();
      sourceRef.current = null;
      setState("IDLE");
      return;
    }
    setState("CONNECTING");
    const source = new EventSource("/api/v1/stream", { withCredentials: true });
    sourceRef.current = source;

    source.onopen = () => {
      setState("CONNECTED");
      setError(null);
    };

    source.onerror = () => {
      if (source.readyState === EventSource.CLOSED) {
        setState("UNAVAILABLE");
      } else {
        setState("RECONNECTING");
      }
    };

    const listener = (event: MessageEvent<string>) => {
      counter.current += 1;
      const receivedAt = new Date().toISOString();
      let data: Record<string, unknown> = {};
      try {
        data = JSON.parse(event.data) as Record<string, unknown>;
      } catch {
        data = { raw: event.data };
      }
      const type = event.type && event.type !== "message" ? event.type : String(data.type ?? data.event ?? "stream");
      if (type === "stream.resync" && data.refetchRequired === true) {
        setResyncReason(typeof data.reason === "string" ? data.reason : "REPLAY_GAP");
      }
      setEvents((previous) =>
        [{ id: event.lastEventId || `local-${counter.current}`, type, receivedAt, data }, ...previous].slice(
          0,
          MAX_EVENTS,
        ),
      );
      setLastEventAt(receivedAt);
    };

    source.onmessage = listener;
    ["stream.resync", "telemetry.event", "incident.created", "incident.updated", "diagnosis.completed", "recovery.proposed",
      "recovery.approved", "recovery.verified", "system.heartbeat"].forEach((type) => {
      source.addEventListener(type, listener as EventListener);
    });

    return () => {
      source.close();
      sourceRef.current = null;
    };
  }, [session?.authenticated]);

  const value = useMemo<StreamContextValue>(
    () => ({ state, events, lastEventAt, resyncReason, error, clear: () => setEvents([]) }),
    [state, events, lastEventAt, resyncReason, error],
  );

  return <StreamContext.Provider value={value}>{children}</StreamContext.Provider>;
}

export function useStream(): StreamContextValue {
  const context = useContext(StreamContext);
  if (!context) throw new Error("useStream must be used inside StreamProvider");
  return context;
}
