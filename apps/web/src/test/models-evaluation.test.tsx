import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";

import { api } from "../lib/api";
import { ModelsPage } from "../pages/ModelsPage";

describe("ModelsPage evaluation validity", () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("hides historical metrics unless the service explicitly marks the evaluation valid", async () => {
    vi.spyOn(api.reports, "models").mockResolvedValue({
      status: "AVAILABLE",
      models: {
        default_model: "logs_only",
        models: [{
          name: "logs_only",
          version: "simulated-v1-seed-42",
          task: "supervised_fault_classification",
          artifact: "logs_only.joblib",
          loaded: true,
          trained_at: null,
          metrics_summary: { test: { accuracy: 1.0, n_samples: 42 } },
          notes: [],
          evaluation_validity: {
            status: "invalid",
            benchmark_usable: false,
            reason: "Legacy evaluation split reuses template families.",
          },
        }],
      },
    } as never);

    render(<MemoryRouter><ModelsPage /></MemoryRouter>);

    expect(await screen.findByText("Evaluation is not accepted")).toBeInTheDocument();
    expect(screen.getByText(/reuses fault-specific log template families/i)).toBeInTheDocument();
    expect(screen.queryByText("1.000")).not.toBeInTheDocument();
    expect(screen.queryByText("42 test samples")).not.toBeInTheDocument();
  });

  it("shows evaluation metrics only when service metadata explicitly says VALID", async () => {
    vi.spyOn(api.reports, "models").mockResolvedValue({
      status: "AVAILABLE",
      models: {
        default_model: "logs_only",
        models: [{
          name: "logs_only",
          version: "simulated-v2",
          task: "supervised_fault_classification",
          artifact: "logs_only.joblib",
          loaded: true,
          trained_at: null,
          metrics_summary: { test: { accuracy: 0.875, n_samples: 40 } },
          notes: [],
          evaluation_validity: {
            status: "valid",
            benchmark_usable: true,
            reason: "Held-out evaluation is sufficiently large and independent.",
          },
        }],
      },
    } as never);

    render(<MemoryRouter><ModelsPage /></MemoryRouter>);

    expect(await screen.findByText("Synthetic evaluation")).toBeInTheDocument();
    expect(screen.getByText("0.875")).toBeInTheDocument();
    expect(screen.getByText("40 test samples")).toBeInTheDocument();
  });

  it("keeps grouped but undersized evaluation metrics hidden", async () => {
    vi.spyOn(api.reports, "models").mockResolvedValue({
      status: "AVAILABLE",
      models: {
        default_model: "logs_only",
        models: [{
          name: "logs_only",
          version: "simulated-v2",
          task: "supervised_fault_classification",
          artifact: "logs_only.joblib",
          loaded: true,
          trained_at: null,
          metrics_summary: { test: { accuracy: 0.875, n_samples: 40 } },
          notes: [],
          evaluation_validity: {
            status: "limited",
            benchmark_usable: false,
            reason: "Only five template families per class are available.",
          },
        }],
      },
    } as never);

    render(<MemoryRouter><ModelsPage /></MemoryRouter>);

    expect(await screen.findByText(/only five template families per class/i)).toBeInTheDocument();
    expect(screen.queryByText("0.875")).not.toBeInTheDocument();
    expect(screen.queryByText("40 test samples")).not.toBeInTheDocument();
  });
});
