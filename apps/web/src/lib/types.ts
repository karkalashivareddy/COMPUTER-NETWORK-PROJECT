export type OperatingMode =
  | "LIVE"
  | "REPLAY"
  | "SIMULATED"
  | "OFFLINE"
  | "DEGRADED"
  | "UNAVAILABLE";

export type Severity = "CRITICAL" | "HIGH" | "MEDIUM" | "LOW" | "INFO";

export type IncidentStatus =
  | "DETECTED"
  | "CORRELATED"
  | "DIAGNOSED"
  | "ACKNOWLEDGED"
  | "INVESTIGATING"
  | "MITIGATED"
  | "VERIFIED"
  | "RESOLVED";

export interface PageResponse<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
  generatedAt: string;
}

export interface ApiError {
  code: string;
  message: string;
  correlationId?: string;
  details?: Record<string, unknown>;
  timestamp?: string;
}

export interface SessionResponse {
  authenticated: boolean;
  email: string | null;
  displayName: string | null;
  roles: string[];
  message: string | null;
}

export interface CsrfResponse {
  headerName: string;
  parameterName: string;
  token: string;
}

export interface DependencyStatus {
  status: string;
  latencyMs?: number;
  role?: string;
  semantics?: string;
  detail?: unknown;
}

export interface SystemHealth {
  status: "UP" | "DEGRADED" | "UNAVAILABLE";
  generatedAt: string;
  dependencies: Record<string, DependencyStatus>;
  topologyCounts: Record<string, number>;
  telemetryWindowMinutes: number;
  telemetryModes: string[];
  latestObservation: string | null;
  dataSourceSemantics: string;
  warnings: string[];
  lab: {
    status: string;
    reason: string;
    liveEvidenceAvailable: boolean;
  };
}

export interface SystemOverview {
  generatedAt: string;
  incidents: Record<string, number>;
  health: SystemHealth;
}

export interface DeviceNode {
  id: string;
  name: string;
  kind: string;
  siteId: string;
  siteName: string;
  managementIp: string;
  expectedState: string;
  observedState: string;
  stateSource: string;
  mode: OperatingMode | string;
  x: number;
  y: number;
  interfaceCount: number;
  openIncidents: number;
}

export interface LinkEdge {
  id: string;
  name: string;
  source: string;
  target: string;
  sourceInterface: string;
  targetInterface: string;
  capacityMbps: number;
  expectedState: string;
  observedState: string;
  mode: OperatingMode | string;
}

export interface ServiceNode {
  id: string;
  name: string;
  kind: string;
  port: number;
  deviceId: string;
  critical: boolean;
  expectedState: string;
  observedState: string;
  mode: OperatingMode | string;
}

export interface TopologyResponse {
  generatedAt: string;
  source: string;
  stateSemantics: string;
  mode: string;
  devices: DeviceNode[];
  links: LinkEdge[];
  services: ServiceNode[];
}

export interface InterfaceView {
  id: string;
  name: string;
  deviceId: string;
  ipv4: string;
  ifIndex: number;
  adminState: string;
  expectedOperState: string;
  observedOperState: string;
  stateSource: string;
  speedMbps: number;
}

export interface RouteView {
  id: string;
  prefix: string;
  nextHop: string;
  protocol: string;
  mode: string;
  source: string;
}

export interface PeerView {
  id: string;
  protocol: string;
  area: string;
  expectedState: string;
  observedState: string;
  mode: string;
}

export interface ConfigurationView {
  id: string;
  version: string;
  capturedAt: string;
  content: string;
  redacted: boolean;
  sha256: string;
}

export interface DeviceDetail {
  id: string;
  name: string;
  kind: string;
  siteId: string;
  siteName: string;
  managementIp: string;
  vendor: string;
  model: string;
  expectedState: string;
  observedState: string;
  stateSource: string;
  mode: OperatingMode | string;
  updatedAt: string | null;
  interfaces: InterfaceView[];
  routes: RouteView[];
  peers: PeerView[];
  configurations: ConfigurationView[];
  services: ServiceNode[];
  links: LinkEdge[];
}

export interface DeviceDetailResponse {
  device: DeviceDetail;
  incidents: Record<string, unknown>[];
  source: string;
  warnings: string[];
}

export interface PathView {
  sourceId: string;
  targetId: string;
  deviceIds: string[];
  linkIds: string[];
  hopCount: number;
  stateAssessment: string;
  semantics: string;
  limitations: string[];
}

export interface BlastRadius {
  rootDeviceId: string;
  semantics: string;
  affectedDevices: string[];
  affectedServices: string[];
  unaffectedDevices: string[];
  availableAlternatePaths: number;
  limitations: string[];
}

export interface ConfigDiff {
  leftId: string;
  rightId: string;
  lines: { kind: string; text: string }[];
  note: string;
}

export interface NormalizedEvent {
  eventId: string;
  observedAt: string;
  ingestedAt?: string;
  deviceId: string;
  interfaceId?: string;
  eventType: string;
  category?: string;
  severity: Severity | string;
  message: string;
  template?: string;
  mode: OperatingMode | string;
  experimentId?: string;
  provenance?: string;
  [key: string]: unknown;
}

export interface TelemetrySummary {
  total?: number;
  errors?: number;
  warnings?: number;
  affectedDevices?: number;
  modes?: string[];
  latestObservation?: string | null;
  bySeverity?: { severity: string; count: number }[];
  byCategory?: { category: string; count: number }[];
  [key: string]: unknown;
}

export interface RateBucket {
  bucket: string;
  count: number;
  errors?: number;
  [key: string]: unknown;
}

export interface MetricRow {
  metric: string;
  unit: string;
  deviceId?: string;
  average: number;
  maximum: number;
  minimum?: number;
  samples: number;
  latestObservation?: string;
  [key: string]: unknown;
}

export interface ProbeRow {
  observationId: string;
  probeType: string;
  sourceId: string;
  target: string;
  deviceId?: string;
  success: boolean;
  latencyMs: number;
  lossPct: number;
  jitterMs: number;
  observedAt: string;
  mode: string;
  [key: string]: unknown;
}

export interface PredictionRow {
  predictionId: string;
  incidentId?: string;
  predictedClass: string;
  confidence: number;
  modelVersion: string;
  fusionMethod: string;
  mode: string;
  createdAt: string;
  [key: string]: unknown;
}

export interface IncidentSummary {
  id: string;
  title: string;
  summary: string;
  status: IncidentStatus | string;
  severity: Severity | string;
  mode: OperatingMode | string;
  faultClass: string;
  confidence: number;
  source: string;
  owner: string;
  version: number;
  createdAt: string;
  updatedAt: string;
  detectedAt: string;
  resolvedAt: string | null;
  affectedDevices: string[];
}

export interface DiagnosisView {
  id: string;
  predictedClass: string;
  confidence: number;
  confidenceSemantics: string;
  modelVersion: string;
  fusionMethod: string;
  explanation: string;
  unknown: boolean;
  mode: string;
  createdAt: string;
  rootCauseCandidates: {
    id: string;
    deviceId: string;
    deviceName: string;
    score: number;
    rationale: string;
    rank: number;
  }[];
}

export interface EvidenceRow {
  id: string;
  eventId: string;
  kind: string;
  summary: string;
  source: string;
  observedAt: string;
  ingestedAt?: string;
  supports: boolean;
  confidence: number;
  mode: string;
  freshness: string;
  rawRef?: string;
}

export interface IncidentNote {
  id: string;
  author: string;
  body: string;
  createdAt: string;
}

export interface RecoveryAction {
  id: string;
  incidentId: string;
  actionType: string;
  targetDeviceId: string;
  parameters: Record<string, unknown>;
  rationale: string;
  requestedBy: string;
  approvedBy: string;
  status: string;
  failureReason: string;
  verificationStatus: string;
  createdAt: string;
  executedAt: string | null;
  version: number;
}

export interface VerificationRow {
  id: string;
  probeType: string;
  target: string;
  success: boolean;
  detail: string;
  mode: string;
  createdAt: string;
}

export interface IncidentDetail {
  incident: IncidentSummary & { diagnosis?: DiagnosisView };
  diagnosis: DiagnosisView | Record<string, never>;
  evidence: EvidenceRow[];
  notes: IncidentNote[];
  recoveries: RecoveryAction[];
  timeline: NormalizedEvent[];
  warnings: string[];
}

export interface IncidentStats {
  total: number;
  open: number;
  resolved: number;
  critical: number;
  high: number;
  generatedAt: string;
  source: string;
}

export interface RecoveryView {
  action: RecoveryAction;
  verifications: VerificationRow[];
  allowedActions: string[];
  executionSemantics: string;
}

export interface DiagnosisResponse {
  id: string;
  createdAt: string;
  mode: string;
  predictedClass: string;
  classDescription: string;
  confidence: number;
  confidenceSemantics: string;
  unknown: boolean;
  modelVersion: string;
  fusionMethod: string;
  explanation: string;
  rootCauseCandidates: {
    deviceId: string;
    deviceName: string;
    score: number;
    rationale: string;
    rank: number;
  }[];
  evidence: EvidenceRow[];
  contradictingEvidence: EvidenceRow[];
  affectedDevices: string[];
  affectedServices: string[];
  limitations: string[];
  topologySource: string;
  incidentId: string | null;
  ml: {
    available: boolean;
    modelVersion: string | null;
    error: string | null;
    note: string | null;
  };
  featureContributions: Record<string, number>;
  features: Record<string, number>;
}

export interface MlModelInfo {
  [key: string]: unknown;
}

export interface CopilotResponse {
  mode: string;
  question: string;
  answer: string;
  bullets: string[];
  citations: string[];
  limitations: string[];
  generatedAt: string;
  grounded: boolean;
}

export interface AuditRow {
  id: string;
  actor: string;
  action: string;
  resourceType: string;
  resourceId: string;
  outcome: string;
  details?: Record<string, unknown> | string;
  correlationId?: string;
  createdAt: string;
  [key: string]: unknown;
}

export interface UserRow {
  id: string;
  email: string;
  displayName: string;
  roles: string[];
}

export interface StreamStatus {
  activeClients: number;
  boundedReplay: number;
  heartbeatSeconds: number;
  transport: string;
  note: string;
}
