# NetSentinel AI — Project Requirements

Status: authoritative requirements baseline, maintained with the acceptance matrix.
Last reviewed: 2026-12-04.

## 1. Product definition
NetSentinel AI is a network-intelligence platform with a real virtual-network laboratory, telemetry ingestion, analytical storage, trained diagnosis models, topology-aware root-cause analysis, incident management, an inspectable evidence ledger, controlled recovery and historical replay.

Tagline: **Detect. Diagnose. Explain. Recover. Verify.**

Research question: *Does combining network logs, numerical telemetry and network topology improve fault classification and root-cause localization compared with logs-only diagnosis?* This is a hypothesis to measure, not a claim.

## 2. Users and roles
| Role | Purpose | Core permissions |
|---|---|---|
| Administrator | Owns sources, users, lab and settings | full configuration, recovery approval/execution, audit export |
| Network Operator | Runs the network and experiments | telemetry ingest, start allowlisted scenarios, propose/execute approved recovery |
| Network Analyst | Investigates incidents | read evidence, create notes/diagnoses, acknowledge incidents |
| Viewer | Read-only observer | read non-sensitive dashboards and reports |

Authorization is enforced server-side. The frontend may hide actions but never supplies authority.

## 3. Functional requirements
### FR-1 Topology and inventory
- Store Network, Site, Device (Router/Switch/Host), Interface, Link, Subnet and Service in Neo4j.
- Expose physical topology independently from calculated reachability.
- Support snapshots and expected-versus-observed state.
- Provide bounded graph traversal, pagination and search.

### FR-2 Telemetry ingestion
- Accept normalized syslog, ICMP/DNS/TCP/HTTP probe observations, interface/routing observations and approved offline imports.
- Every row carries event id, source, observation/ingestion UTC timestamps, category, severity, correlation id, provenance/mode and schema version.
- Redact sensitive fields; quarantine malformed events; deduplicate by event id.
- Persist to ClickHouse with explicit retry semantics; never claim exactly-once.

### FR-3 Log normalization
- Protocol-aware parsing and Drain3-style template persistence in the ML/collector layer.
- Parser version recorded. Raw observations immutable for retention.
- Normalized events must not be silently replaced by model predictions.

### FR-4 Fault intelligence
- Rule engine, logs-only ML, multimodal ML, anomaly detection and hybrid diagnosis.
- Unknown/insufficient-evidence state supported.
- Explanations show model version, feature contributions, supporting/contradicting evidence and limitations.
- No arbitrary score presented as calibrated probability.

### FR-5 Topology-aware root cause
- Correlate observations in bounded windows.
- Resolve affected devices/interfaces/services against a topology snapshot.
- Rank candidates using dependency/reachability/alternate paths, evidence and contradictions.
- Produce a traceable diagnosis. Correlation is not causality.

### FR-6 Incidents and evidence
- Lifecycle: DETECTED → CORRELATED → DIAGNOSED → ACKNOWLEDGED → INVESTIGATING → MITIGATED → VERIFIED → RESOLVED, with valid reopen/exception paths.
- Duplicate suppression, severity, assignment, notes, search/filter/pagination, history, audit.
- Evidence ledger references original observations, probes, topology/configuration snapshots, model predictions and verification.
- Resolution requires independent verification, not merely command success.

### FR-7 Controlled experiments
- Allowlisted scenario catalogue, isolated targets only, bounded parameters, lock, max duration, preconditions, cleanup and audit.
- Ground truth hidden from inference until evaluation.
- Offline replay is clearly labeled and never pretended to be live evidence.

### FR-8 Recovery
- PROPOSE → VALIDATE → APPROVE → EXECUTE → VERIFY → AUDIT.
- Only authorized roles and allowlisted lab actions. Global timeout. Independent probes decide verification.
- No unrestricted self-healing or arbitrary shell execution.

### FR-9 Product workspace
Pages required by the directive are delivered in vertical slices. Only completed capabilities are exposed as active; planned ones show an explicit availability state, not fake controls.

### FR-10 Reports, copilot and academy
- JSON/CSV (and PDF where implemented) exports contain identity, provenance, time range, mode and limitations.
- Copilot is evidence-grounded; deterministic baseline works without an LLM; it never executes infrastructure.
- Network Academy explains only concepts demonstrated by the project, with lab references.

## 4. Non-functional requirements
- Java 21, stable Spring Boot; React + strict TypeScript; Python ML service; Neo4j and ClickHouse authoritative stores.
- No PostgreSQL/MySQL/MongoDB as an application database.
- WCAG 2.2 AA target; keyboard support; reduced motion; responsive at 320–1920 px.
- Route-level code splitting and lazy-loaded visualization libraries.
- Authenticated SSE with heartbeat, reconnection, bounded replay and visible stale/disconnected state.
- Structured logs, correlation IDs, liveness/readiness, dependency degradation.
- Docker Compose with core/lab/monitoring/dev profiles; loopback-only databases.
- Reproducible builds, pinned dependencies, CI checks, security scanning and documented known limitations.
- No secrets or private telemetry in Git.

## 5. Definition of release
Release requires truthful end-to-end evidence. Live-lab claims are BLOCKED unless real Containerlab/FRRouting experiments ran on this host. Offline replay is not live-lab verification. See `ACCEPTANCE_MATRIX.md` and `IMPLEMENTATION_STATUS.md`.
