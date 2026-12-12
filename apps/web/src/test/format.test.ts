import { describe, expect, it } from "vitest";

import { formatBytes, formatNumber, formatPercent, titleCase, truncate } from "../lib/format";
import { modeClass, normalizeMode, severityClass, statusClass } from "../lib/mode";

describe("format helpers", () => {
  it("formats numbers with grouping and fixed digits", () => {
    expect(formatNumber(1234.5, 2)).toBe("1,234.50");
    expect(formatNumber(null)).toBe("—");
  });

  it("formats percentages", () => {
    expect(formatPercent(0.256, 1)).toBe("25.6%");
    expect(formatPercent(undefined)).toBe("—");
  });

  it("formats bytes with unit scaling", () => {
    expect(formatBytes(0)).toBe("0 B");
    expect(formatBytes(1536)).toBe("1.5 KB");
  });

  it("truncates long strings", () => {
    expect(truncate("abcdef", 4)).toBe("abc…");
    expect(truncate("abc", 4)).toBe("abc");
  });

  it("title-cases enum values", () => {
    expect(titleCase("LINK_FAILURE")).toBe("Link Failure");
    expect(titleCase("high-latency")).toBe("High Latency");
  });
});

describe("mode helpers", () => {
  it("maps every declared operating mode to a distinct class", () => {
    expect(modeClass("LIVE")).toBe("mode-live");
    expect(modeClass("REPLAY")).toBe("mode-replay");
    expect(modeClass("SIMULATED")).toBe("mode-simulated");
    expect(modeClass("OFFLINE")).toBe("mode-offline");
    expect(modeClass("DEGRADED")).toBe("mode-degraded");
    expect(modeClass("UNAVAILABLE")).toBe("mode-unavailable");
  });

  it("never silently coerces an unknown mode to a healthy label", () => {
    expect(normalizeMode("something-else")).toBe("UNKNOWN");
    expect(modeClass("something-else")).toBe("mode-unavailable");
  });

  it("keeps offline simulated evaluation data in the simulated category", () => {
    expect(normalizeMode("SIMULATED_OFFLINE")).toBe("SIMULATED");
    expect(modeClass("SIMULATED_OFFLINE")).toBe("mode-simulated");
  });

  it("maps severities and statuses", () => {
    expect(severityClass("CRITICAL")).toBe("sev-critical");
    expect(severityClass("INFO")).toBe("sev-info");
    expect(statusClass("UP")).toBe("status-good");
    expect(statusClass("DOWN")).toBe("status-bad");
    expect(statusClass("PROPOSED")).toBe("status-warn");
    expect(statusClass("CONFIGURED_UNVERIFIED")).toBe("status-warn");
  });
});
