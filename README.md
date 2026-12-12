# NetSentinel AI

**Detect. Diagnose. Explain. Recover. Verify.**

NetSentinel AI is a network intelligence observatory for examining network events alongside a declared topology, measurements and incident evidence. The repository contains a React public site and authenticated console, a Java/Spring API, a Python/FastAPI inference service, Neo4j and ClickHouse integrations, replay tooling, and an isolated Containerlab/FRRouting lab definition.

The research question is whether logs, telemetry and topology together improve diagnosis over logs-only analysis. That is still a hypothesis. The model evaluation uses generated `SIMULATED_OFFLINE` episodes; its scores do not establish performance on real network data.

## Current verification

This checkout is on `codex/release-execution`, based on `163b8e68380536585e2e2a66244750c20563769a`. It is uncommitted, unpushed, and undeployed; the release verdict is **PARTIAL / NOT RELEASE_READY**.

- Backend: the current full suite passed **62 tests**, 0 failures/errors/skips, on Temurin JDK 21. It includes Neo4j 5.26 and ClickHouse 25.8 Testcontainers and verifies replay ingestion persistence/redaction. A focused recovery-verification guard suite passed 4/4. Authenticated end-to-end telemetry through the UI and Nginx remains unverified.
- Web: **25 tests across 10 files** and the production build passed. Edge checks and screenshots for the public landing/login at 320, 360 and 390 px are recorded in [`apps/web/qa-evidence/mobile-2026-12-11/`](apps/web/qa-evidence/mobile-2026-12-11/); that Vite preview was stopped after capture. A loopback-only Nginx preview is currently reachable at http://127.0.0.1:25183 and serves static routes only. No authenticated console/API workflow is claimed from those captures.
- ML: **38 tests passed** with one existing Starlette/AnyIO test-client deprecation warning. Artifact metadata schema checks run before deserialization and model files are root-owned/read-only in the image definition; the current ML image has not been rebuilt.
- Lab probe tests: 4 passed. No live topology, fault experiment, live telemetry, or recovery action has been verified.
- Docker Desktop Engine 29.10.1 is reachable from Ubuntu WSL, and Containerlab 0.83.0 is installed there. Containerlab's official Windows guide says not to use Desktop integration for the target lab distro; it requires a native Linux Docker Engine alongside Containerlab. No lab nodes were deployed. The exact native-runtime setup requires owner approval; existing Docker Desktop workloads remain untouched.

See [`docs/planning/RELEASE_EXECUTION.md`](docs/planning/RELEASE_EXECUTION.md), [`docs/planning/DEFECT_REGISTER.md`](docs/planning/DEFECT_REGISTER.md), and the historical/current-status note in [`docs/planning/ACCEPTANCE_MATRIX.md`](docs/planning/ACCEPTANCE_MATRIX.md).

## Architecture

```mermaid
flowchart LR
  Browser[React website and console] -->|same-origin REST and SSE| API[Java 21 Spring API]
  API --> Graph[(Neo4j: topology, users, incidents, audit)]
  API --> Events[(ClickHouse: telemetry and measurements)]
  API -->|internal request| ML[FastAPI model inference]
  Replay[Explicitly labeled replay script] --> API
  Lab[Isolated Containerlab and FRRouting configuration] -. no backend control adapter .-> API
```

The Java service owns authentication, topology, incidents, recovery orchestration and audit. Python owns model artifacts and inference. The browser cannot call the ML service directly. Replay data is labeled `REPLAY` / `SIMULATED_OFFLINE`; only evidence from an attested, running lab can be called `LIVE`.

## Local Compose quick start

Prerequisites: Docker Engine with Compose v2 or newer. The default host ports are loopback-bound; check that they are free before starting. The web app is at `http://127.0.0.1:15180`, the API at `http://127.0.0.1:18088`, Neo4j at `127.0.0.1:7474/7687`, and ClickHouse at `127.0.0.1:18123/19000`. The ML service has no host port. Prometheus is available only with the `monitoring` profile at `127.0.0.1:19090`.

```powershell
Copy-Item .env.example .env
notepad .env
# Set unique, strong NEO4J_PASSWORD and CLICKHOUSE_PASSWORD values; save the file.
docker compose --profile core up -d --build
docker compose --profile core ps
```

Compose intentionally fails if database passwords are empty. The example file contains no working credentials. For an explicitly local development seed, set `NETSENTINEL_DEV_SEED=true` and a unique `NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD` in the ignored `.env` file before the first backend startup. This creates development-only accounts such as `admin@netsentinel.local`; the entered password is never printed by the initializer. Keep seed disabled for production. Do not reuse those accounts or passwords outside a local test environment. The console has no public sign-up or password-reset flow.

The repository's default ports may already be occupied by another project. Do not stop unrelated containers; use a separately reviewed Compose override and a distinct project name if you need parallel instances. Never reuse the existing project's database volumes for a test stack.

## Model preparation and verification

The ML Docker image is built from the repository root so it can run the tracked episode generator and training code. It generates `SIMULATED_OFFLINE` artifacts, writes a SHA-256/runtime manifest, then verifies the manifest and pinned dependency versions before joblib loading. Joblib artifacts are pickle-based: load only locally generated or otherwise trusted bundles.

For local Python checks:

```powershell
python -m venv apps/ml-service/.venv
apps/ml-service/.venv/Scripts/python.exe -m pip install -r apps/ml-service/requirements.txt
apps/ml-service/.venv/Scripts/python.exe ml/training/prepare_artifacts.py
apps/ml-service/.venv/Scripts/python.exe -m pytest -q apps/ml-service/tests
```

Generated model weights are local build outputs and are not source-controlled. The evaluation report records their simulated dataset mode, split and limitations. A perfect result on this generated dataset is not evidence of generalization or multimodal improvement.

## Network lab status

`network-lab/topologies/netsentinel-lab.clab.yml` declares five FRRouting routers and five Linux hosts, with five allowlisted scenarios. Its scenario scripts are local operator tools, not a backend control adapter. The backend currently fails closed when a live adapter is unavailable. Ubuntu WSL can reach Docker Desktop, but official Containerlab guidance requires a native Linux Docker Engine in the lab distro for host-side links; live validation remains blocked pending owner approval for that setup. The topology disables external access and bridge masquerading, uses a non-overlapping management subnet, and pins image digests. Replay data is not a substitute for a live run.

See [`network-lab/README.md`](network-lab/README.md) for the declared topology and scenario boundaries.

## Development checks

```powershell
# Backend (JDK 21)
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot'
cd apps/backend
.\mvnw.cmd test

# Frontend
cd ..\web
npm ci
npm run test
npm run build

# ML (from repository root after preparing the venv above)
cd ..\..
apps/ml-service/.venv/Scripts/python.exe -m pytest -q apps/ml-service/tests
```

For current fresh results and exact pending gates, use the release checkpoint. Do not treat historical results in older planning notes as current.

## Repository map

- `apps/backend/` — Spring Boot REST/SSE API, auth, incidents, topology, recovery, ClickHouse and Neo4j access.
- `apps/ml-service/` — FastAPI inference, model loading, request validation and service tests.
- `apps/web/` — React/TypeScript public landing page and authenticated operations console.
- `ml/` — simulated episode generation, model training and evaluation.
- `datasets/` — schemas and provenance manifest for generated data.
- `network-lab/` — declared local Containerlab topology, FRR configuration and bounded scenarios/scripts.
- `scripts/` — replay and API smoke utilities.
- `docs/` — requirements, research, release evidence, risks and runbooks.

## Landing page evidence

The following genuine production-preview screenshots show the declared graph illustration. The diagram is explicitly labeled as configuration-derived and not a live status view.

- [Desktop, 1440 × 1000](docs/qa/evidence/2026-12-11-web/screenshots/home-1440x1000.png)
- [Mobile, 390 × 844](docs/qa/evidence/2026-12-11-web/screenshots/home-390x844.png)

No cloud deployment, third-party network test, security certification, production-scale result or live Containerlab result is claimed.
