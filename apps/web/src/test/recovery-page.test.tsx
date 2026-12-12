import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";

import { api } from "../lib/api";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({ hasRole: () => true }),
}));

import { RecoveryPage } from "../pages/RecoveryPage";

describe("RecoveryPage server-approved action handling", () => {
  beforeEach(() => {
    vi.spyOn(api.recovery, "actions").mockResolvedValue({
      allowedActions: [],
      semantics: "No control adapter is configured.",
    });
    vi.spyOn(api.recovery, "timeline").mockResolvedValue([]);
    vi.spyOn(api.incidents, "list").mockResolvedValue({
      items: [],
      total: 0,
      page: 0,
      size: 100,
      generatedAt: "",
    });
    vi.spyOn(api.devices, "options").mockResolvedValue([]);
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("does not offer local fallback actions when the server approves none", async () => {
    render(<MemoryRouter><RecoveryPage /></MemoryRouter>);

    expect(await screen.findByText("No recovery actions are enabled")).toBeInTheDocument();
    expect(screen.getByText("No control adapter is configured.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /propose action/i })).toBeDisabled();
    expect(screen.queryByText("BGP_SESSION_RESET")).not.toBeInTheDocument();
    expect(screen.queryByText("OSPF_PROCESS_RESTART")).not.toBeInTheDocument();
  });

  it("shows an unavailable state and keeps proposal disabled when the allowlist request fails", async () => {
    vi.spyOn(api.recovery, "actions").mockRejectedValue(new Error("Action registry unavailable"));
    render(<MemoryRouter><RecoveryPage /></MemoryRouter>);

    expect(await screen.findByText("Action registry unavailable")).toBeInTheDocument();
    expect(screen.getByText("Recovery actions unavailable")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /propose action/i })).toBeDisabled();
    expect(screen.queryByText("BGP_SESSION_RESET")).not.toBeInTheDocument();
  });
});
