# Environment Audit — 2026-12-04

## Host
| Item | Observed |
|---|---|
| OS | Microsoft Windows 11 Home Single Language, build 10.0.26300, 64-bit |
| Repository | `C:\Users\karka\COMPUTER-NETWORK-PROJECT` |
| Git | 2.53.0.1; branch `main`; **no commits yet**; remote `https://github.com/karkalashivareddy/COMPUTER-NETWORK-PROJECT`; upstream `origin/main` gone |
| Initial working tree | Only `.git`; no user source files to preserve |
| CPU/RAM/disk | Not yet captured as authoritative benchmark hardware; record before performance claims |
| Java | JDK 21.0.13 (Temurin) installed; `JAVA_HOME` currently resolves to JDK 25 for Maven, so builds must set JDK 21 explicitly |
| Maven | Not installed globally; Maven Wrapper generated for backend (Maven 3.10.2) |
| Node/npm | Node 24.19.0, npm available |
| Python | 3.13 |
| Docker | Client/server 29.10.1, Compose v5.8.1 (Windows Docker Desktop) |
| WSL2 | Ubuntu 26.04 LTS, running kernel 6.18.33.2-microsoft-standard-WSL2 |
| Containerlab | 0.83.0 installed inside Ubuntu WSL |
| Docker inside WSL | **BLOCKED**: `/var/run/docker.sock` absent; Docker Desktop WSL integration disabled. `containerlab` cannot launch nodes in this state. |

## Ports / existing runtime
Existing unrelated Docker containers and applications are running, including services on host ports 5173, 8080, 9090, 3000 and others. NetSentinel therefore uses distinct host ports: web `15180`, backend `18088`, ML `18000`, Prometheus `19090`, Neo4j `7474/7687`, ClickHouse `18123/19000`.

No NetSentinel process existed at audit time. No duplicate NetSentinel runtime was created.

## Capabilities and blockers
| Capability | State | Consequence |
|---|---|---|
| Build Java/React/Python | AVAILABLE | proceed |
| Neo4j/ClickHouse via Windows Docker | AVAILABLE pending image pull | proceed with real DB verification |
| Testcontainers (Java) | EXPECTED AVAILABLE via Docker Desktop | verify with actual test runs |
| Containerlab topology | BLOCKED (Docker integration absent in WSL) | P1 live-lab gate cannot be claimed; provide configs/scripts + precise enablement steps |
| FRRouting containers | BLOCKED for same reason | no fabricated live telemetry |
| Privileged network changes | NOT AUTHORIZED | do not alter host/university networks |
| Offline replay | AVAILABLE | implement and label SIMULATED/OFFLINE |

## Enabling the live lab (requires user/admin action)
1. In Docker Desktop → Settings → Resources → WSL Integration, enable integration for Ubuntu and apply.
2. In WSL run `docker version` and verify a server section.
3. Run `containerlab version` and deploy a trivial topology.
4. Then run `network-lab/scripts/deploy.sh` and `network-lab/scripts/healthcheck.sh`.
No system setting was changed by this audit.

## Research access
Web access is available (Maven Central, start.spring.io and documentation were reachable). Any source that could not be fetched is noted in `docs/research/REFERENCES.md`.
