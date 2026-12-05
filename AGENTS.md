# Repository instructions

## Product
NetSentinel AI — AI-assisted network log analysis, topology-aware fault classification and explainable root-cause diagnosis. Working title/domain: Computer Networks, AIOps, network observability, network automation.

## Non-negotiables
- Never fabricate telemetry, model metrics, test outcomes, experiment results, or deployment claims.
- Every operational value shown in the UI must trace to ClickHouse, Neo4j, the ML service, or a declared health probe.
- Live, replay, simulated, offline, degraded and unavailable states must be visibly distinct.
- The Java backend owns auth, incidents, topology, recovery orchestration and audit. The Python service owns model artifacts, inference and explainability.
- Never let a browser, model, log payload, or uploaded file execute shell commands or choose arbitrary network targets.
- Recovery and chaos operations are allowlisted, bounded, authorized and must be independently verified.
- Do not commit secrets, credentials, generated build output, volumes, private telemetry or packet captures.

## Development commands
- Backend: `cd apps/backend && .\mvnw.cmd test` (set JAVA_HOME to JDK 21 if needed)
- Frontend: `cd apps/web && npm ci && npm run test && npm run build`
- ML: `cd apps/ml-service && .venv\Scripts\python -m pytest`
- Core services: `docker compose --profile core up -d --build`
- Lab: requires a Linux/WSL2 host with Docker and Containerlab; see `network-lab/README.md`.

## Architecture decisions
Record decisions in `docs/decisions/`. Keep `docs/planning/ACCEPTANCE_MATRIX.md` and `docs/planning/IMPLEMENTATION_STATUS.md` accurate. Do not mark IMPLEMENTED_UNVERIFIED as VERIFIED.
