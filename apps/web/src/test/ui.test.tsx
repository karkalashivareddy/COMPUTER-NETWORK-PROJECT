import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { ModeBadge, Notice, SeverityBadge, StatusBadge } from "../components/ui";

describe("UI badges", () => {
  it("renders a mode badge with the declared mode text", () => {
    render(<ModeBadge mode="SIMULATED" />);
    expect(screen.getByText("Simulated")).toBeInTheDocument();
  });

  it("falls back to UNAVAILABLE rather than an empty badge", () => {
    render(<ModeBadge mode={null} />);
    expect(screen.getByText("Unknown")).toBeInTheDocument();
  });

  it("renders severity and status labels", () => {
    render(
      <>
        <SeverityBadge severity="CRITICAL" />
        <StatusBadge status="DETECTED" />
      </>,
    );
    expect(screen.getByText("Critical")).toBeInTheDocument();
    expect(screen.getByText("Detected")).toBeInTheDocument();
  });

  it("renders notice content", () => {
    render(<Notice title="Heads up">Live evidence is unavailable.</Notice>);
    expect(screen.getByText("Heads up")).toBeInTheDocument();
    expect(screen.getByText("Live evidence is unavailable.")).toBeInTheDocument();
  });
});
