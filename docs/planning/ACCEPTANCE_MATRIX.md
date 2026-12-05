# Acceptance Matrix — NetSentinel AI

**Status date:** 2026-12-05  
**Verified against:** real Neo4j (`netsentinel-neo4j-1`, 7474/7687) and ClickHouse (`netsentinel-clickhouse-1`, 18123/19000) containers via Docker Compose `--profile core`; ML service (`netsentinel-ml-service-1`, 18000); backend (`netsentinel-backend-1`, 18088).  
**Evidence script:** `scripts/smoke_test.py` (authenticated end-to-end API smoke test).  
**Labels:** `VERIFIED` = exercised end-to-end with observed values; `IMPLEMENTED_UNVERIFIED` = code written, compiles/builds, but not end-to-end evidenced (or evidence limited); `BLOCKED` = cannot be completed on this host without an unauthorized/privileged change.

---

## P0–P2: Foundation, persistence, ML

| # | Acceptance criterion | Status | Evidence / observed values | Notes |
|---|---|---|---|---|
| P0-1 | Repository builds (Java/React/Python) | VERIFIED | Backend image builds via Docker Compose; `mvnw` compiles; `npm ci && npm run build && npm run test` earlier green; ML pytest 16 pass | Backend unit test `contextLoads` has 1 environmental error (Testcontainers cannot start `neo4j:latest` — Docker WSL blocker). 12 other unit tests pass, 0 failures. |
| P0-2 | Distinct host ports (web 15180, backend 18088, ML 18000, Prometheus 19090, Neo4j 7474/7687, ClickHouse 18123/19000) | VERIFIED | `docker ps` shows all mappings; smoke test hits backend on 18088 | |
| P1-1 | Containerlab topology + FRR configs + scripts written | IMPLEMENTED_UNVERIFIED | `network-lab/` package present (topology, 5 FRR routers + 5 hosts, 5 fault scenarios, deploy/inject/recover/verify/collect-evidence scripts) | Live deploy BLOCKED: Docker Desktop WSL integration disabled (`/var/run/docker.sock` absent in WSL). Scripts are the deliverable; exact enablement steps documented in `ENVIRONMENT_AUDIT.md`. |
| P1-2 | Live lab execution | BLOCKED | — | Requires Docker Desktop → Resources → WSL Integration enabled for Ubuntu + `containerlab` deploy. No privileged/system change authorized. Replay is NOT live evidence. |
| P2-1 | Neo4j schema + declared topology seed (10 devices, 10 links) | VERIFIED | Smoke test topology: devices=10, links=10, source=NEO4J.declared_topology | `GraphInitializer` ensures 29 constraints, 11 indexes |
| P2-2 | ClickHouse schema + telemetry ingestion + retention (90 days) | VERIFIED | Smoke test telemetry summary total=24, events returned=3, metrics=7, rate buckets=4 | ClickHouseSchemaInitializer: 10 statements, retention=90 days |
| P2-3 | Telemetry `modes` serialized as list; ClickHouse `java.sql.Array` → `List<String>` | VERIFIED | Smoke test telemetry summary modes=['REPLAY']; no Array cast error | Fixed `TelemetryRepository.summary()` + `experiments()` via `stringList()` helper |
| P2-4 | Replay ingestion labelled REPLAY / SIMULATED_OFFLINE, experiment `sim-offline-v1` | VERIFIED | Smoke test experiment provenance: `sim-offline-v1`, modes=['REPLAY']; replay script accepted=12, measurements=84 | Explicitly NOT live evidence |
| P3-1 | ML artifacts trained + registry + model cards | VERIFIED | 4 joblib artifacts + `model_metadata.json`; `ml/evaluation/RESULTS.md` (SIMULATED_OFFLINE) | Metrics labelled SIMULATED_OFFLINE; not calibrated probability |
| P3-2 | ML pytest suite passes | VERIFIED | 16 tests pass (earlier run) | `cd apps/ml-service; .venv\Scripts\python -m pytest` |

---

## P3–P5: Diagnosis, incidents, recovery, auth, core APIs

| # | Acceptance criterion | Status | Evidence / observed values | Notes |
|---|---|---|---|---|
| P4-1 | Deterministic rule engine + diagnosis evidence mapping (canonical + legacy event types) | VERIFIED | Smoke test diagnosis: mode=REPLAY, class=CONGESTION, confidence=0.879, ml=True, evidence=8, unknown=False | RuleEngine normalizes `CONGESTION_OBSERVED` and legacy `congestion` |
| P4-2 | Incident persistence: list + detail, temporal + JSON-parameter handling | VERIFIED | Smoke test incident list total=6, detail status=DIAGNOSED severity=HIGH hasDiagnosis=True evidence=8 warnings=0 | `IncidentRepository.instant()` handles ZonedDateTime/LocalDateTime/string; recovery `parameters` JSON-serialized |
| P4-3 | Diagnosis mode derivation (events vs metrics only) | VERIFIED | `modeOf(events, metrics)`; replay with metrics yields REPLAY diagnosis | No 500 on replay data |
| P4-4 | Audit service: details persisted as JSON string, temporal hardened, no Map-as-property | VERIFIED | Smoke test audit trail returned=5 | `AuditService` injects `ObjectMapper`; audit `details` JSON string |
| P5-1 | Auth (csrf/login/session), CSRF cookie + header, roles | VERIFIED | Smoke test csrf session: authenticated=True roles=[ADMIN,ANALYST,OPERATOR,VIEWER] | Cookie + CSRF, not localStorage tokens |
| P5-2 | Core APIs: topology, devices, device detail, configurations, blast radius, telemetry rate/metrics | VERIFIED | Smoke test: topology 10/10; device inventory total=10 returned=5; blast radius affectedDevices=9; rate buckets=4; metrics=7 | Device inventory previously 500 (Cypher WHERE syntax) — fixed in `TopologyRepository.devices()` |
| P5-3 | SSE event stream status | VERIFIED | Smoke test event stream status PASS | `EventSource("/api/v1/stream", withCredentials=true)` |

---

## P6–P7: Copilot, recovery, reports, audit, experiments

| # | Acceptance criterion | Status | Evidence / observed values | Notes |
|---|---|---|---|---|
| P7-1 | Copilot deterministic grounded assistant | VERIFIED | Smoke test copilot: grounded=True, citations=3 | Not generative; `grounded=false` when no records matched |
| P7-2 | Recovery allowlist bounded (5 actions) | VERIFIED | Smoke test recovery allowlist: BGP_SESSION_RESET, CONFIG_ROLLBACK, INTERFACE_RESTORE, OSPF_PROCESS_RESTART, SERVICE_RESTART | `RecoveryService` allowlist |
| P7-3 | Recovery proposal + approval succeed | VERIFIED | Smoke test recovery proposal status=PROPOSED; approval status=APPROVED | `interfaceName` parameter (not `interface`) |
| P7-4 | Recovery execution honesty: refused, never falsely marked executed | VERIFIED | Smoke test recovery execution honesty: refused HTTP 503, "Live lab control is disabled. Recovery was not executed" | No live control adapter; execute refused |
| P7-5 | Recovery verification honesty: requires EXECUTED + independent probe evidence | VERIFIED | Smoke test recovery verification honesty: refused HTTP 409, "Independent verification requires an EXECUTED action" | Verification never inferred from intent |
| P7-6 | Reports overview + system overview | VERIFIED | Smoke test reports overview PASS, system overview PASS | Fixed `ReportService` ClickHouse `java.sql.Array` → `List` cast |
| P7-7 | Experiment provenance: sim-offline-v1, modes=['REPLAY'] | VERIFIED | Smoke test experiment provenance row | LIVE requires mode=LIVE + provenance=containerlab |

---

## P8–P9: Frontend, security, docs, release

| # | Acceptance criterion | Status | Evidence / observed values | Notes |
|---|---|---|---|---|
| P8-1 | Frontend build + tests | VERIFIED | Earlier: `npm run test` → 2 files, 12 tests passed; `npm run build` succeeds | Frontend unchanged since last green run |
| P8-2 | Dev session auth cookies + CSRF (no localStorage tokens) | VERIFIED | Covered by P5-1 / smoke test csrf session | |
| P8-3 | Live/replay/simulated/offline/degraded/unavailable visibly distinct | VERIFIED | All smoke outputs label mode=REPLAY / SIMULATED_OFFLINE; health deps show ml=READY, labControl=UNAVAILABLE | |
| P9-1 | Acceptance matrix + implementation status docs | VERIFIED | This document + `IMPLEMENTATION_STATUS.md` | |
| P9-2 | No fabricated telemetry/metrics/deployment claims | VERIFIED | All metrics labelled SIMULATED_OFFLINE; live lab BLOCKED honestly | Per AGENTS.md non-negotiable |

---

## Blocker summary

| Blocker | Status | Required to unblock |
|---|---|---|
| Live Containerlab execution | BLOCKED | Docker Desktop → Settings → Resources → WSL Integration enabled for Ubuntu; `docker version` server reachable in WSL; `containerlab deploy`. No privileged/system change authorized by this agent. |
| Testcontainers `neo4j:latest` (backend `contextLoads` test) | BLOCKED (environmental) | Same Docker WSL integration requirement; 12 of 13 unit tests pass, 0 failures. |

---

## How to reproduce the verified smoke test

```powershell
# Ensure Docker Compose core profile is up (Neo4j, ClickHouse, ML, backend):
docker compose --profile core up -d --build

# Backend must be reachable on http://127.0.0.1:18088 and ML on 18000.
cd C:\Users\karka\COMPUTER-NETWORK-PROJECT
python scripts/smoke_test.py --password 'NetSentinel!2026'
```

All smoke checks passed on 2026-12-05: health UP, telemetry modes list, device inventory, topology, ML available, diagnosis REPLAY/CONGESTION ml=True evidence=8, incident list+detail, recovery allowlist+proposal+approval+execution-honesty+verification-honesty, copilot grounded, audit trail, reports overview, experiment provenance `sim-offline-v1`/['REPLAY'], admin users, event stream.
