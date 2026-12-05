# Master Implementation Plan

## Strategy
Deliver dependency-ordered vertical slices. Each slice must leave the repository buildable and must add acceptance evidence. Avoid parallel duplicate persistence adapters or decorative pages.

## Target architecture
```
Browser (React SPA, nginx)
          │ REST + SSE (session auth, CSRF)
          ▼
Java 21 / Spring Boot ──────────────► Python FastAPI ML service
   │            │                            │
   │            └──── evidence / inference ──┘
   ▼
Neo4j (graph, auth, incidents, audit)   ClickHouse (raw/normalized telemetry, predictions)
          ▲                                    ▲
          └──────── collectors / replay ───────┘
                       │
          Containerlab + FRRouting (isolated lab; live control restricted)
```

## Phase plan and gates
| Phase | Scope | Gate |
|---|---|---|
| P0 | Audit, requirements, ADRs, monorepo, build/CI foundation, design tokens | Repository builds; services documented |
| P1 | Containerlab topology, FRR configs, addressing, probes, baseline and fault scripts | Real isolated observations **or** exact blocker documented |
| P2 | Neo4j schema/seed, ClickHouse schema/retention, ingestion, normalization, real DB tests | Telemetry persisted and queried; graph state persists |
| P3 | Dataset pipeline, baseline/multimodal/anomaly models, registry, model cards | Actual trained artifacts + measured evaluation |
| P4 | Graph algorithms, correlation, RCA ranking, blast radius, evidence ledger, incidents | Reproducible diagnosis and traceable persisted incident |
| P5 | Auth/RBAC, core APIs, command center, topology, devices, telemetry, logs, incidents | Integrated operator workflow succeeds |
| P6 | Digital twin, chaos lab, time machine, packet journey, config detective, analytics, benchmark | Advanced operations are genuine, not placeholders |
| P7 | Copilot, recovery proposals/execution/verification, reports, audit | Full diagnose→recover→verify workflow |
| P8 | Security, resilience, accessibility, responsive, browser, performance, CI | Mandatory checks pass or failures are explicit |
| P9 | Academic report, model/dataset cards, demo guide, release notes | Verifiable evidence; no false release claim |

## Current execution order
1. Environment audit and blockers.
2. Repository/contracts/build foundation.
3. Infrastructure: Neo4j + ClickHouse, then backend persistence.
4. ML contract and artifacts.
5. Backend vertical APIs and SSE.
6. Frontend workspace pages.
7. Integration/E2E/security/responsive verification.
8. Academic and release documentation.

## Definition of done for a requirement
Implementation + automated test (where automatable) + runtime evidence + documented limitation + acceptance matrix row. `IMPLEMENTED_UNVERIFIED` never becomes `VERIFIED` from compilation, container health or HTTP 200 alone.

## Out of scope unless separately approved
Cloud deployment, unrestricted packet capture, production multi-tenancy, intrusion detection claims, autonomous remediation, enterprise-only Neo4j algorithms. No PostgreSQL/MySQL/MongoDB application database.
