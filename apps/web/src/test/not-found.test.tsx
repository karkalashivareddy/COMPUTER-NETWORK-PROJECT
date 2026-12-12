import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({
    session: { authenticated: true, email: "operator@example.test", displayName: "Operator", roles: ["OPERATOR"] },
    loading: false,
    logout: vi.fn(),
  }),
}));

vi.mock("../context/StreamContext", () => ({
  useStream: () => ({ state: "IDLE", events: [], lastEventAt: null, error: null, clear: vi.fn() }),
}));

import { App } from "../App";

describe("protected route fallback", () => {
  it("explains an unknown route and offers a working return path", () => {
    render(
      <MemoryRouter initialEntries={["/workspace/missing"]}>
        <App />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "That route is not available" })).toBeInTheDocument();
    expect(screen.getByText(/address may have changed/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Return to overview" })).toHaveAttribute("href", "/overview");
  });
});
