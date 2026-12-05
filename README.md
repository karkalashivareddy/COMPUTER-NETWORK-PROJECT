# NetSentinel AI

**Detect. Diagnose. Explain. Recover. Verify.**

NetSentinel AI is a network intelligence platform combining a virtual network laboratory, telemetry ingestion, analytical storage in ClickHouse, a topology-aware operational graph in Neo4j, trained fault-classification models and explainable incident diagnosis.

> **Honest status:** the application, offline analytics and model pipeline are implemented and verified against real Neo4j/ClickHouse containers where evidenced in the acceptance matrix. Live Containerlab execution is **BLOCKED on this host** because Docker Desktop WSL integration is disabled. See `docs/planning/ENVIRONMENT_AUDIT.md` and `docs/planning/IMPLEMENTATION_STATUS.md`.

## Start here
- Architecture: `docs/planning/MASTER_IMPLEMENTATION_PLAN.md` (target architecture + phase plan)
- Implementation status: `docs/planning/IMPLEMENTATION_STATUS.md`
- Acceptance evidence: `docs/planning/ACCEPTANCE_MATRIX.md`

## Quick start (Windows + Docker Desktop)
```powershell
Copy-Item .env.example .env
docker compose --profile core up -d --build
Start-Process http://localhost:15180
```
Development seed login is printed in backend logs when `NETSENTINEL_DEV_SEED=true`. Change it in `.env`.

## Repository layout
`apps/web` React workspace; `apps/backend` Java 21 Spring Boot API; `apps/ml-service` FastAPI inference/training; `network-lab` Containerlab/FRRouting definitions; `collectors` telemetry agents; `infrastructure` databases and monitoring; `docs` engineering/academic evidence; `contracts` shared API schemas.

## Tests
```powershell
cd apps/backend; $env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot'; .\mvnw.cmd test
cd apps/web; npm ci; npm run test; npm run build
cd apps/ml-service; .venv\Scripts\python -m pytest
```

## Limitations
No cloud deployment is claimed. The bundled replay dataset is `SIMULATED_OFFLINE`, not live network evidence. Neo4j Community and ClickHouse are single-node local deployments. See `SECURITY.md` and `docs/planning/IMPLEMENTATION_STATUS.md` (known blockers).
