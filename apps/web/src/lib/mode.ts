import type { OperatingMode } from "./types";

export const MODE_SEMANTICS: Record<string, string> = {
  LIVE: "Observed from the live lab. Independently verifiable evidence.",
  REPLAY: "Replayed from stored observations. Not current live state.",
  SIMULATED: "Declared or synthetically generated. Not observed live.",
  SIMULATED_OFFLINE: "Generated offline evaluation data. Not observed live.",
  OFFLINE: "Produced without a live network connection.",
  DEGRADED: "Result computed with a dependency unavailable; coverage is partial.",
  UNAVAILABLE: "No evidence available. Values must not be inferred.",
};

export function modeClass(mode?: string | null): string {
  switch ((mode ?? "").toUpperCase()) {
    case "LIVE":
      return "mode-live";
    case "REPLAY":
      return "mode-replay";
    case "SIMULATED":
    case "SIMULATED_OFFLINE":
      return "mode-simulated";
    case "OFFLINE":
      return "mode-offline";
    case "DEGRADED":
      return "mode-degraded";
    default:
      return "mode-unavailable";
  }
}

export function severityClass(severity?: string | null): string {
  switch ((severity ?? "").toUpperCase()) {
    case "CRITICAL":
      return "sev-critical";
    case "HIGH":
      return "sev-high";
    case "MEDIUM":
      return "sev-medium";
    case "LOW":
      return "sev-low";
    default:
      return "sev-info";
  }
}

export function statusClass(status?: string | null): string {
  switch ((status ?? "").toUpperCase()) {
    case "UP":
    case "HEALTHY":
    case "READY":
    case "RESOLVED":
    case "VERIFIED":
    case "PASS":
    case "SUCCESS":
    case "EXECUTED":
      return "status-good";
    case "DEGRADED":
    case "WARNING":
    case "MEDIUM":
    case "MITIGATED":
    case "INVESTIGATING":
    case "ACKNOWLEDGED":
    case "PROPOSED":
    case "APPROVED":
    case "CONFIGURED_UNVERIFIED":
      return "status-warn";
    case "DOWN":
    case "CRITICAL":
    case "FAILED":
    case "FAIL":
    case "REJECTED":
      return "status-bad";
    case "DETECTED":
    case "CORRELATED":
    case "DIAGNOSED":
      return "status-accent";
    default:
      return "status-unknown";
  }
}

export function normalizeMode(mode?: string | null): OperatingMode | "UNKNOWN" {
  const value = (mode ?? "").toUpperCase();
  if (value === "SIMULATED_OFFLINE") return "SIMULATED";
  if (["LIVE", "REPLAY", "SIMULATED", "OFFLINE", "DEGRADED", "UNAVAILABLE"].includes(value)) {
    return value as OperatingMode;
  }
  return "UNKNOWN";
}
