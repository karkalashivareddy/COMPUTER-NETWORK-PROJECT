import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({ session: { authenticated: true } }),
}));

import { StreamProvider, useStream } from "../context/StreamContext";

class FakeEventSource {
  static OPEN = 1;
  static CLOSED = 2;
  static instances: FakeEventSource[] = [];
  readyState = FakeEventSource.OPEN;
  onopen: ((event: Event) => void) | null = null;
  onerror: ((event: Event) => void) | null = null;
  private listeners = new Map<string, EventListener[]>();

  constructor() {
    FakeEventSource.instances.push(this);
  }

  addEventListener(type: string, listener: EventListener) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), listener]);
  }

  close() {
    this.readyState = FakeEventSource.CLOSED;
  }

  emit(type: string, data: Record<string, unknown>) {
    const event = { type, data: JSON.stringify(data), lastEventId: "42" } as MessageEvent<string>;
    this.listeners.get(type)?.forEach((listener) => listener(event));
  }
}

function StreamStateProbe() {
  const stream = useStream();
  return <div role="status">{stream.resyncReason ?? "no-resync"}</div>;
}

describe("stream resync notification", () => {
  afterEach(() => {
    cleanup();
    FakeEventSource.instances = [];
    vi.unstubAllGlobals();
  });

  it("surfaces server resync requests to authenticated console state", async () => {
    vi.stubGlobal("EventSource", FakeEventSource);
    render(
      <StreamProvider>
        <StreamStateProbe />
      </StreamProvider>,
    );

    const source = await waitFor(() => {
      expect(FakeEventSource.instances).toHaveLength(1);
      return FakeEventSource.instances[0];
    });

    act(() => source.emit("stream.resync", { reason: "REPLAY_GAP", latestSequence: 42, refetchRequired: true }));

    expect(screen.getByRole("status")).toHaveTextContent("REPLAY_GAP");
  });
});
