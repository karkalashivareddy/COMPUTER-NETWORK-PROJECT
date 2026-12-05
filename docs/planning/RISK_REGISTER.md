# Risk Register

| ID | Risk | Likelihood | Impact | Mitigation | Status |
|---|---|---|---|---|---|
| R-01 | WSL Docker integration disabled blocks live Containerlab | High | High | Implement full topology/scripts and offline replay; document exact enablement; never claim live verification | OPEN (BLOCKER) |
| R-02 | Host port conflicts with unrelated projects | High | Medium | Dedicated ports 15180/18088/18000/18123/19000; preflight check; no process killing | MITIGATED |
| R-03 | Neo4j/ClickHouse image tag drift | Medium | Medium | Pin image tags; record verified versions; healthchecks | MITIGATED |
| R-04 | ClickHouse is not exactly-once | Medium | High | Stable event ids, `ReplacingMergeTree` or dedupe queries, explicit document of at-least-once semantics | MITIGATED |
| R-05 | Model metrics overstated from simulated data | High | High | Label dataset SIMULATED_OFFLINE everywhere; separate live evaluation; no fabricated results | MITIGATED |
| R-06 | Cross-store inconsistency | Medium | Medium | Neo4j owns domain; ClickHouse owns telemetry; stable IDs; pending delivery/reconciliation; degraded states | MITIGATED |
| R-07 | Unauthorized chaos/recovery | Low | Critical | Allowlist, role checks, lab target allowlist, bounds, lock, timeouts, audit; live disabled by default | MITIGATED |
| R-08 | Prompt injection via logs | Medium | High | Treat evidence as quoted data; deterministic copilot; no tool execution; explicit provider interface | MITIGATED |
| R-09 | Missing Java 21 in build shell | Medium | Medium | Maven wrapper + documented `JAVA_HOME`; CI uses 21 | MITIGATED |
| R-10 | Frontend scope exceeds verified backend | High | Medium | Vertical slices; feature availability states; no fake controls | OPEN |
| R-11 | SSH/credentials accidentally committed | Low | High | `.gitignore`, env-only secrets, secret scan in CI | MITIGATED |
| R-12 | Performance targets not met | Medium | Low | Measure on documented hardware; report misses honestly | OPEN |
