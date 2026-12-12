# Security verification record

**Date:** 2026-12-11
**Scope:** source/config review, focused tests, and an isolated backend database integration suite; not a penetration test or ASVS certification.

| Control | Evidence / result | Residual state |
|---|---|---|
| Secret defaults and host binding | Compose requires DB passwords, defaults seeding off, binds web to loopback; existing stack unchanged | Updated Compose not started; production runtime not observed |
| Backend production credentials | `ProductionCredentialValidator` rejects missing/weak/reused credentials, enabled seed and reports variable names only; 6 focused tests passed | Full runtime configuration and all application profiles still need review |
| Model trust/readiness | Local generated manifest hash/runtime checks precede joblib loading; missing/corrupt readiness returns 503; 19 tests passed | The running Compose ML container is an older image; no current-source image rebuild or supply-chain scan |
| Public ML access | `/ml/` explicitly returns 404 in final Nginx image; ML host port removed from Compose | Container check confirmed HTTP 404; current-source production Compose network path remains untested |
| Recovery safety | Incident VERIFIED/RESOLVED transitions require relevant successful independent evidence in focused tests | No authenticated backend control adapter; execution remains blocked |
| Bootstrap / limiter | Create-only bootstrap and bounded atomic local limiter covered by focused tests | Limiter is single-process; no shared storage/trusted proxy policy |
| Lab evidence scripts | Safe allowlists/path containment and runtime attestation added; shell syntax and negative ID cases passed | No actual lab or cleanup-on-interruption test |
| Git history credential scan | Two commits scanned with a custom redacted heuristic; one old public demo credential was found in repository history. Its value is intentionally not reproduced. Current replay/smoke commands no longer include a default identity or command-line password | Gitleaks unavailable; heuristic is not a secret scanner. No real private credential has been confirmed. Do not reuse the public historical value. No history rewrite or credential rotation was performed |

Open risks: service-identity registry and live provenance, SSE audience/session revocation/backpressure, request-size/depth validation, pagination, BGP action mismatch, full auth/CSRF/role matrix, host Docker/WSL isolation, missing adapter and lack of dependency/image scanning. See NS-005, NS-006, NS-008, NS-010–NS-018, NS-021–NS-023 and NS-026 in `docs/planning/DEFECT_REGISTER.md`.
