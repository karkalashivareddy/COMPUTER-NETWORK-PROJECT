# Security policy

## Authorized scope

NetSentinel AI is an educational network observability laboratory. Connect it only to networks and devices you own or are explicitly authorized to test. The checked-in network lab is local and uses fixed declared resources; it is not a general-purpose scanner or command runner.

## Reporting

Do not open a public issue containing credentials, private telemetry, packet payloads or exploit details. Contact the repository owner privately. Do not include secrets in screenshots, test logs or bug reports.

## Current controls and boundaries

- Compose requires non-empty Neo4j and ClickHouse passwords; `.env.example` contains empty values, not deployable credentials. Local ports are intended to bind to loopback.
- Development seed is disabled by default. If explicitly enabled for a local demonstration, provide a unique bootstrap password in ignored `.env`; never reuse seeded accounts in production.
- The Python model service is internal to the Compose network; the public Nginx configuration has no ML proxy path.
- Runtime training is disabled by default. Joblib artifacts are pickle-based and are loaded only from a local manifest-verified bundle; do not accept uploaded models.
- Recovery fails closed without a configured scoped control adapter. No host Docker socket is exposed to the web application.
- Logs, telemetry and configuration text are untrusted input. The deterministic copilot has no infrastructure execution tools.
- Replay data is explicitly `SIMULATED_OFFLINE`; it cannot support a live claim.

These statements describe source/configuration controls under review, not a full security verification. The existing running Compose stack predates this branch and was not restarted. See [`docs/planning/DEFECT_REGISTER.md`](docs/planning/DEFECT_REGISTER.md) and [`docs/planning/RELEASE_EXECUTION.md`](docs/planning/RELEASE_EXECUTION.md) for current test status and residual risks.

## Known residual risks

- Live Containerlab execution and recovery are not verified in this environment.
- The backend still has open telemetry provenance, SSE authorization/replay and request-boundary issues listed in the defect register.
- The login limiter remains process-local and is not a shared multi-instance control.
- No ASVS certification or completed penetration test is claimed.