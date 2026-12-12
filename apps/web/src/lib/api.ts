import type {
  AuditRow,
  BlastRadius,
  ConfigDiff,
  ConfigurationView,
  CopilotResponse,
  CsrfResponse,
  DeviceDetailResponse,
  DeviceNode,
  DiagnosisResponse,
  IncidentDetail,
  IncidentStats,
  IncidentSummary,
  LinkEdge,
  MetricRow,
  MlModelInfo,
  NormalizedEvent,
  PageResponse,
  PathView,
  PredictionRow,
  ProbeRow,
  RateBucket,
  RecoveryAction,
  RecoveryView,
  ServiceNode,
  SessionResponse,
  StreamStatus,
  SystemHealth,
  SystemOverview,
  TelemetrySummary,
  TopologyResponse,
  UserRow,
} from "./types";

const API_ROOT = "/api/v1";

export class ApiRequestError extends Error {
  readonly status: number;
  readonly code: string;
  readonly correlationId?: string;
  readonly details?: Record<string, unknown>;

  constructor(status: number, code: string, message: string, correlationId?: string, details?: Record<string, unknown>) {
    super(message);
    this.name = "ApiRequestError";
    this.status = status;
    this.code = code;
    this.correlationId = correlationId;
    this.details = details;
  }
}

let csrfState: CsrfResponse | null = null;
let csrfInFlight: Promise<CsrfResponse> | null = null;
const AUTH_PROBE_TIMEOUT_MS = 8_000;

async function fetchWithTimeout(input: RequestInfo | URL, init: RequestInit = {}, timeoutMs = AUTH_PROBE_TIMEOUT_MS): Promise<Response> {
  const controller = new AbortController();
  const timeout = globalThis.setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(input, { ...init, signal: controller.signal });
  } finally {
    globalThis.clearTimeout(timeout);
  }
}

export async function ensureCsrf(force = false): Promise<CsrfResponse> {
  if (!force && csrfState) return csrfState;
  if (!force && csrfInFlight) return csrfInFlight;
  csrfInFlight = fetchWithTimeout(`${API_ROOT}/auth/csrf`, { credentials: "include" })
    .then(async (response) => {
      if (!response.ok) throw await toError(response);
      const body = (await response.json()) as CsrfResponse;
      csrfState = body;
      return body;
    })
    .finally(() => {
      csrfInFlight = null;
    });
  return csrfInFlight;
}

function authHeaders(init?: RequestInit): Headers {
  const headers = new Headers(init?.headers);
  if (!headers.has("Accept")) headers.set("Accept", "application/json");
  if (init?.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const correlationId = globalThis.crypto?.randomUUID?.();
  if (correlationId) headers.set("X-Correlation-Id", correlationId);
  return headers;
}

async function toError(response: Response): Promise<ApiRequestError> {
  let code = `HTTP_${response.status}`;
  let message = response.statusText || "Request failed";
  let correlationId: string | undefined;
  let details: Record<string, unknown> | undefined;
  try {
    const body = (await response.json()) as Record<string, unknown>;
    if (typeof body.code === "string") code = body.code;
    if (typeof body.message === "string") message = body.message;
    if (typeof body.correlationId === "string") correlationId = body.correlationId;
    if (body.details && typeof body.details === "object") details = body.details as Record<string, unknown>;
  } catch {
    // Non-JSON error body: keep the HTTP status text.
  }
  return new ApiRequestError(response.status, code, message, correlationId, details);
}

async function request<T>(path: string, init: RequestInit = {}, retry = true, timeoutMs?: number): Promise<T> {
  const method = (init.method ?? "GET").toUpperCase();
  const headers = authHeaders(init);
  if (method !== "GET" && method !== "HEAD" && method !== "OPTIONS") {
    const csrf = await ensureCsrf();
    headers.set(csrf.headerName, csrf.token);
  }
  const requestInit: RequestInit = { ...init, headers, credentials: "include" };
  const response = timeoutMs
    ? await fetchWithTimeout(`${API_ROOT}${path}`, requestInit, timeoutMs)
    : await fetch(`${API_ROOT}${path}`, requestInit);
  if (response.status === 403 && retry && method !== "GET") {
    await ensureCsrf(true);
    return request<T>(path, init, false, timeoutMs);
  }
  if (response.status === 401) {
    if (typeof window !== "undefined") window.dispatchEvent(new Event("netsentinel:unauthorized"));
    throw await toError(response);
  }
  if (!response.ok) throw await toError(response);
  if (response.status === 204) return undefined as T;
  const contentType = response.headers.get("content-type") ?? "";
  if (!contentType.includes("application/json")) return (await response.text()) as T;
  return (await response.json()) as T;
}

function query(params: Record<string, string | number | boolean | null | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === "") continue;
    search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : "";
}

export const api = {
  auth: {
    session: () => request<SessionResponse>("/auth/session", {}, true, AUTH_PROBE_TIMEOUT_MS),
    login: (email: string, password: string) =>
      request<SessionResponse>("/auth/login", { method: "POST", body: JSON.stringify({ email, password }) }),
    logout: () => request<void>("/auth/logout", { method: "POST" }),
    resetCsrf: () => ensureCsrf(true),
  },
  system: {
    health: () => request<SystemHealth>("/system/health"),
    overview: () => request<SystemOverview>("/system/overview"),
  },
  topology: {
    all: () => request<TopologyResponse>("/topology"),
    state: () => request<Record<string, unknown>>("/topology/state"),
    paths: (sourceId: string, targetId: string, maxPaths = 5) =>
      request<PathView[]>(`/topology/paths${query({ sourceId, targetId, maxPaths })}`),
    blastRadius: (deviceId: string) => request<BlastRadius>(`/topology/blast-radius/${encodeURIComponent(deviceId)}`),
    snapshots: () => request<Record<string, unknown>[]>("/topology/snapshots"),
    services: () => request<ServiceNode[]>("/services"),
  },
  devices: {
    list: (params: { search?: string; kind?: string; siteId?: string; page?: number; size?: number } = {}) =>
      request<PageResponse<DeviceNode>>(`/devices${query(params)}`),
    options: () => request<{ id: string; name: string; kind?: string }[]>("/devices/options"),
    detail: (id: string) => request<DeviceDetailResponse>(`/devices/${encodeURIComponent(id)}`),
    configurations: (id: string) =>
      request<ConfigurationView[]>(`/devices/${encodeURIComponent(id)}/configurations`),
    path: (id: string, targetId: string, maxPaths = 5) =>
      request<PathView[]>(`/devices/${encodeURIComponent(id)}/path${query({ targetId, maxPaths })}`),
    configuration: (id: string) => request<ConfigurationView>(`/configurations/${encodeURIComponent(id)}`),
    diff: (id: string, againstId: string) =>
      request<ConfigDiff>(`/configurations/${encodeURIComponent(id)}/diff${query({ againstId })}`),
  },
  telemetry: {
    events: (
      params: {
        deviceId?: string;
        severity?: string;
        category?: string;
        eventType?: string;
        search?: string;
        mode?: string;
        experimentId?: string;
        since?: string;
        until?: string;
        limit?: number;
      } = {},
    ) => request<PageResponse<NormalizedEvent>>(`/telemetry/events${query(params)}`),
    summary: (windowMinutes = 60) =>
      request<TelemetrySummary>(`/telemetry/summary${query({ windowMinutes })}`),
    rate: (windowMinutes = 120) => request<RateBucket[]>(`/telemetry/rate${query({ windowMinutes })}`),
    metrics: (windowMinutes = 120) => request<MetricRow[]>(`/telemetry/metrics${query({ windowMinutes })}`),
    series: (metric: string, windowMinutes = 120) =>
      request<Record<string, unknown>[]>(
        `/telemetry/metrics/${encodeURIComponent(metric)}/series${query({ windowMinutes })}`,
      ),
    probes: (target?: string, limit = 100) => request<ProbeRow[]>(`/telemetry/probes${query({ target, limit })}`),
    predictions: (limit = 50) => request<PredictionRow[]>(`/telemetry/predictions${query({ limit })}`),
  },
  incidents: {
    list: (params: { status?: string; severity?: string; search?: string; page?: number; size?: number } = {}) =>
      request<PageResponse<IncidentSummary>>(`/incidents${query(params)}`),
    stats: () => request<IncidentStats>("/incidents/stats"),
    detail: (id: string) => request<IncidentDetail>(`/incidents/${encodeURIComponent(id)}`),
    create: (body: { title: string; summary?: string; severity?: string; faultClass?: string; deviceId?: string }) =>
      request<IncidentSummary>("/incidents", { method: "POST", body: JSON.stringify(body) }),
    transition: (id: string, body: { expectedVersion: number; nextStatus: string; note?: string }) =>
      request<IncidentSummary>(`/incidents/${encodeURIComponent(id)}/status`, {
        method: "PATCH",
        body: JSON.stringify(body),
      }),
    addNote: (id: string, body: string) =>
      request<{ id: string; createdAt: string }>(`/incidents/${encodeURIComponent(id)}/notes`, {
        method: "POST",
        body: JSON.stringify({ body }),
      }),
  },
  diagnoses: {
    run: (body: {
      deviceId?: string;
      windowMinutes?: number;
      createIncident?: boolean;
      title?: string;
      experimentId?: string;
    }) => request<DiagnosisResponse>("/diagnoses", { method: "POST", body: JSON.stringify(body) }),
    modelStatus: () => request<Record<string, unknown>>("/diagnoses/model-status"),
  },
  recovery: {
    actions: () => request<{ allowedActions: string[]; semantics: string }>("/recovery/actions"),
    timeline: (limit = 50) => request<RecoveryAction[]>(`/recovery${query({ limit })}`),
    view: (id: string) => request<RecoveryView>(`/recovery/${encodeURIComponent(id)}`),
    propose: (
      incidentId: string,
      body: { actionType: string; targetDeviceId?: string; parameters?: Record<string, unknown>; rationale: string },
    ) =>
      request<RecoveryView>(`/recovery/incidents/${encodeURIComponent(incidentId)}`, {
        method: "POST",
        body: JSON.stringify(body),
      }),
    approve: (id: string, note?: string) =>
      request<RecoveryView>(`/recovery/${encodeURIComponent(id)}/approve`, {
        method: "POST",
        body: JSON.stringify({ note }),
      }),
    reject: (id: string, note?: string) =>
      request<RecoveryView>(`/recovery/${encodeURIComponent(id)}/reject`, {
        method: "POST",
        body: JSON.stringify({ note }),
      }),
    execute: (id: string) =>
      request<RecoveryView>(`/recovery/${encodeURIComponent(id)}/execute`, { method: "POST" }),
    verify: (id: string, body: { target?: string; attempts?: number } = {}) =>
      request<RecoveryView>(`/recovery/${encodeURIComponent(id)}/verify`, {
        method: "POST",
        body: JSON.stringify(body),
      }),
  },
  reports: {
    overview: () => request<Record<string, unknown>>("/reports/overview"),
    incident: (id: string) => request<Record<string, unknown>>(`/reports/incidents/${encodeURIComponent(id)}`),
    experiments: () => request<Record<string, unknown>>("/reports/experiments"),
    models: () => request<{ status: string; models?: MlModelInfo; [key: string]: unknown }>("/reports/models"),
  },
  copilot: {
    ask: (question: string, incidentId?: string) =>
      request<CopilotResponse>("/copilot/ask", {
        method: "POST",
        body: JSON.stringify({ question, incidentId }),
      }),
  },
  admin: {
    audit: (limit = 100) => request<AuditRow[]>(`/admin/audit${query({ limit })}`),
    users: () => request<UserRow[]>("/admin/users"),
    createUser: (body: { email: string; displayName: string; password: string; roles: string[] }) =>
      request<{ id: string; email: string }>("/admin/users", { method: "POST", body: JSON.stringify(body) }),
    labStatus: () => request<Record<string, unknown>>("/admin/lab/status"),
  },
  stream: {
    status: () => request<StreamStatus>("/stream/status"),
  },
};

export type Api = typeof api;

export type DeviceOption = Awaited<ReturnType<Api["devices"]["options"]>>[number];

export type TopologyLink = LinkEdge;
export type TopologyDevice = DeviceNode;
export type RecoveryActionRecord = RecoveryAction;
