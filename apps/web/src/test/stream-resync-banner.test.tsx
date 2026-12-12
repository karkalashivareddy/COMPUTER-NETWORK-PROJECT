import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({
    session: { authenticated: true, email: "operator@example.test", displayName: "Operator", roles: ["OPERATOR"] },
    logout: vi.fn(),
  }),
}));

vi.mock("../context/StreamContext", () => ({
  useStream: () => ({
    state: "CONNECTED",
    events: [],
    lastEventAt: null,
    resyncReason: "REPLAY_GAP",
    error: null,
    clear: vi.fn(),
  }),
}));

import { Layout } from "../components/Layout";

describe("stream resync banner", () => {
  afterEach(cleanup);

  it("prompts an operator to reload authoritative persisted state", () => {
    render(
      <MemoryRouter initialEntries={["/overview"]}>
        <Layout />
      </MemoryRouter>,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(/history gap.*REPLAY_GAP/i);
    expect(screen.getByRole("button", { name: "Reload current data" })).toBeInTheDocument();
  });
});
