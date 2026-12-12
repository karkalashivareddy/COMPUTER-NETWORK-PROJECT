# Final verification report â€” current candidate

**Date:** 2026-12-12
**Baseline:** `163b8e68380536585e2e2a66244750c20563769a`
**Branch:** `codex/release-execution`
**Working tree:** reviewed for direct fast-forward push; ignored local `.env` is excluded
**Verdict:** `PARTIAL / NOT_RELEASE_READY`
**Current-source runtime:** http://localhost:25180/login (isolated Compose project `netsentinel-rc-20261212`; loopback-only ports; separate volumes). Web `/login`, CSRF, authenticated API login/session, Neo4j topology, ClickHouse replay persistence, ML readiness/inference, and backend restart persistence passed the isolated smoke journey. Login was verified through the API; the owner-reported browser form attempt remains unresolved pending a confirmed paste of the 64-character local password value.

## Verified in this execution

| Check | Result | Evidence |
|---|---|---|
| Frontend tests/build | PASS for source/build scope | Latest full run after evaluation-status integration: 11 files / 28 tests passed, exit 0; `npm run build` exit 0. Edge/CDP screenshots were inspected at 320/360/390 for home and login; page widths matched viewport, mobile menu links measured 44px, Escape closed and returned focus, and reduced-motion emulation reduced transitions/animations and disabled smooth scrolling. Model metrics are hidden unless API metadata marks all models benchmark-usable. Evidence: `apps/web/qa-evidence/mobile-2026-12-11/`. |
| Landing/login screenshots | PASS for the listed inspected public views | Microsoft Edge via Playwright CLI against the latest built Nginx image `sha256:af168c52252e372e9c9e32f14d4a435b6ace3a96f5fb30c94188c6b8ccaad8d2`; landing at 1440x1000, 390x844 and 320x844, login at 1440x1000; images were viewed and visually inspected. Evidence index: `docs/qa/evidence/2026-12-11-web/README.md`. |
| ML artifact preparation | PASS for local generated artifacts | 280 `SIMULATED_OFFLINE` episodes, fixed seed and manifest; `apps/ml-service/.venv/Scripts/python.exe ml/training/prepare_artifacts.py`, exit 0 |
| ML tests/inference | PARTIAL | Latest full ML service suite after group split/API validity changes: 47 passed, one existing warning, exit 0. Focused suite: 35 passed, one warning, exit 0. Group audit confirms zero overlap but only five template families/class, leaving 4â€“8 held-out examples/class. No retraining/evaluation, current image rebuild/HTTP smoke, or artifact refresh was run; API reports `invalid`/`limited`/`unknown`, all `benchmark_usable=false` for current artifacts. |
| ML Docker image and HTTP | PASS for availability/inference smoke only | Current-source isolated image reports ready with four models and accepts a real inference request; returned `unknown=true`, so no diagnosis quality claim is made. The full adversarial HTTP matrix was not rerun. |
| Web Docker image / Nginx | PASS for static public-route scope | Current image digest `sha256:af168c52252e372e9c9e32f14d4a435b6ace3a96f5fb30c94188c6b8ccaad8d2`; `nginx -t` passed, `/`, `/login`, `/healthz` returned 200, `/ml/api/v1/ready` returned 404. Evidence: `docs/qa/evidence/2026-12-11-runtime/current-source-nginx-routes-2026-12-11.txt`. API backend was unavailable; login is static only. |
| Backend test suite | PASS for suite scope | Full current suite: 66 tests, 0 failures/errors/skips, exit 0 on Temurin JDK 21.0.13.1 with Neo4j 5.26 and ClickHouse 25.8 Testcontainers. SSE open-stream session revocation remains unimplemented/unverified. |
| Backend focused regressions | PASS for focused scopes | 10 lifecycle/bootstrap/limiter tests, 7 combined session/property/recovery capability tests; Neo4j 5.26 Testcontainers |
| Telemetry provenance boundary | PASS for user-session REPLAY scope | Focused tests reject caller-forged LIVE, derive source/provenance from authenticated principal, ignore caller identity and omit unverified experiment IDs; ClickHouse measurement `source_id` ALTER compiles but was not exercised against disposable ClickHouse; no live collector identity registry exists |
| Lab probe tests | PASS | `python -m unittest discover -s network-lab/tests -v`: 4 passed |
| Lab script safety checks | PASS for static/negative paths | WSL `bash -n` on changed scripts; invalid scenario and traversal identifiers rejected before Docker commands |
| Isolated Compose E2E | PASS for replay scope | Current-source core stack built and started. Public routes and health returned 200; unauthenticated API returned 401; authenticated admin login and CSRF passed; topology reported 10 devices/10 links in `SIMULATED/OFFLINE`; no-CSRF and ANALYST mutations returned 403; a REPLAY event was read back from the API and both ClickHouse raw/normalized tables; ML returned ready/four models/unknown inference; backend restart retained data. Evidence: `docs/qa/evidence/2026-12-12-compose-e2e/compose-e2e.json`. SSE browser delivery was not tested. |
| Replay/smoke credential handling | PASS for syntax and source review | Scripts no longer prefill an admin identity or accept a password on the command line; passwords use a protected environment variable or secure interactive prompt |

## Not verified / blocked

- No authenticated browser console session has been confirmed by the owner; the current-source API login was verified. No SSE-through-Nginx browser delivery was exercised.
- The older web container on port 15180 and its `netsentinel-web:latest` image were removed. The older backend/ML/database services and their volumes remain untouched. Current source runs separately on 25180 with isolated RC volumes.
- No fresh clone build, remote CI run, full repository vulnerability scan/SBOM, performance run, backup/restore exercise, or complete route/role/accessibility review. A pinned CI workflow was added and locally parsed; `npm audit --audit-level=high` found 0 issues across the web lockfile, but Maven, Python, action and container scans remain.
- Docker Desktop Engine 29.10.1 is reachable from Ubuntu WSL, and Containerlab 0.83.0 dry-run parses the corrected topology. The owner approved a native Ubuntu Engine and disabling Desktop integration for Ubuntu only, but the latest check still shows Ubuntu using Docker Desktop?s CLI/socket. CUA is unavailable; native Engine packages are absent. No lab deployment has been verified. The latest read-only check counted 43 Desktop containers. No lab nodes were started.
- No live topology, actual lab telemetry, fault experiment, backend recovery action or independent scenario recovery evidence exists.
- Independent source audit identified unresolved SSE event role/session controls and telemetry partial-write/idempotency risks. Request-time session revalidation is implemented; `AuthSessionLifecycleTest` passes 5/5, proving role downgrade and disabled-account invalidation on the next HTTP request. Open SSE streams still need revocation; the updated full backend suite passed after the HTTP filter change. The ML evaluation audit confirmed train/test overlap for four of five template families in each class; no generalization/comparison claim is supported until a grouped held-out evaluation is run. See `docs/planning/DEFECT_REGISTER.md`.
- Recovery verification now fails closed while no scoped adapter and scenario-specific verifier are registered; no recovery action is currently executable.

See `docs/planning/RELEASE_EXECUTION.md` for current commands, `docs/planning/DEFECT_REGISTER.md` for residual defects, and `docs/planning/RELEASE_EXECUTION.json` for gate status. Historical reports are not fresh evidence.

## Release gate verdict

| Gate | Status | Evidence / remaining requirement |
|---|---|---|
| G01 full audit | PARTIAL | 200 baseline paths inventoried; several high-priority defects remain open and not every route/source was independently audited |
| G02 clean clone | PARTIAL | Deterministic local artifact bootstrap and local service image builds pass; fresh-clone reproduction remains unrun |
| G03 required suites/integrations | PARTIAL | Backend full suite 66 tests, frontend 28 tests/11 files and build, ML 47 tests; current-source isolated Compose E2E passed replay persistence, RBAC denials, inference and restart persistence. Live lab, full browser suite, and complete role matrix remain unverified. |
| G04 secure configuration | PARTIAL | Source hardening and targeted session/config tests passed; request-time account/role refresh is covered by 5 focused tests. Open SSE session revocation, complete role matrix, runtime exposure and secret scanning remain; a previously committed demo credential still requires owner-coordinated rotation. |
| G05 persisted telemetry/SSE | PARTIAL | Authenticated REPLAY ingestion persisted to ClickHouse and was read back after backend restart; SSE-through-Nginx and UI delivery remain unverified |
| G06 live lab | BLOCKED | Containerlab dry-run and topology preflight pass. Owner approved native Engine setup, but Desktop integration must be disabled via UI first; CUA is unavailable and 43 Desktop containers were present in the latest read-only check. No Engine install, Containerlab deployment, or five-scenario evidence |
| G07 safe recovery | BLOCKED | API now advertises no actions until a bounded lab adapter and independent verifier exist; no recovery execution evidence |
| G08 advanced modules | NOT VERIFIED | Historical/time-machine, digital twin, packet journey, experiments and benchmarks not accepted as fully functional |
| G09 web experience | PARTIAL | Public home/login screenshots inspected at 320/360/390; mobile overflow, menu focus/Escape, 44px menu links and reduced-motion pass in Edge. Frontend 28 tests/11 files and production build pass. Current-source login and API routes respond at 25180. Authenticated console screenshots, all routes/roles, axe/manual WCAG and Firefox/WebKit remain. |
| G10 performance | NOT RUN | No measurements under documented workload/device conditions |
| G11 CI/scanning/backup | PARTIAL | Pinned CI workflow source and local YAML validation; npm production dependency audit clean. No remote workflow run, broader scans/SBOM or isolated backup/restore evidence |
| G12 exact-candidate handover | PARTIAL | Exact base, branch diff, test reports and screenshots documented; fresh-clone evidence is absent. Direct push status is confirmed in the handover after publication. |

**Release decision:** `PARTIAL / NOT_RELEASE_READY`. Continue only with the explicit replay/development scope described in the runbook. Live network and recovery claims remain blocked.
