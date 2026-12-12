> **Current audit notice â€” 2026-12-11:** The dated 2026-12-05 measurements below are historical, not fresh verification. Current exact-commit status, newly executed tests and release gates are tracked in [`RELEASE_EXECUTION.md`](RELEASE_EXECUTION.md) and [`RELEASE_EXECUTION.json`](RELEASE_EXECUTION.json). At this checkpoint the verdict is **PARTIAL / NOT_RELEASE_READY**. No full integrated run or live lab run has been evidenced.

**Initial environment check - 2026-12-11 (superseded by the latest runtime update below):** Docker Desktop’s Windows Linux engine is running and accepted Testcontainers connections. Ubuntu WSL has Containerlab, but the command wsl -d Ubuntu -- docker version exits 1 because Docker Desktop integration is not enabled for that distro. The owner approved enabling it; the available Windows computer-control native pipe failed with “The system cannot find the file specified,” so no host setting was changed. To unblock live-lab work, enable Docker Desktop > Settings > Resources > WSL Integration > Ubuntu, apply/restart Docker Desktop, then verify the same command returns both client and server sections. Gitleaks was not found on PATH; no Gitleaks scan is claimed.

# Environment Audit â€” 2026-12-04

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
| Docker inside WSL | BLOCKED for Containerlab: /var/run/docker.sock is the Docker Desktop integration socket; no native Engine is installed. Dry-run parses; actual lab deployment awaits safe Desktop toggle and native Engine setup. |

## Ports / existing runtime
Existing unrelated Docker containers and applications are running, including services on host ports 5173, 8080, 9090, 3000 and others. NetSentinel therefore uses distinct host ports: web `15180`, backend `18088`, ML `18000`, Prometheus `19090`, Neo4j `7474/7687`, ClickHouse `18123/19000`.

No NetSentinel process existed at audit time. No duplicate NetSentinel runtime was created.

## Capabilities and blockers
| Capability | State | Consequence |
|---|---|---|
| Build Java/React/Python | AVAILABLE | proceed |
| Neo4j/ClickHouse via Windows Docker | AVAILABLE pending image pull | proceed with real DB verification |
| Testcontainers (Java) | EXPECTED AVAILABLE via Docker Desktop | verify with actual test runs |
| Containerlab topology | DRY-RUN VERIFIED; actual runtime blocked pending native WSL Docker Engine |
| FRRouting containers | BLOCKED until native WSL Docker Engine is installed and isolated |
| Privileged network changes | NOT AUTHORIZED | do not alter host/university networks |
| Offline replay | AVAILABLE | implement and label SIMULATED/OFFLINE |

## Enabling the live lab (requires user/admin action)
1. In Docker Desktop â†’ Settings â†’ Resources â†’ WSL Integration, enable integration for Ubuntu and apply.
2. In WSL run `docker version` and verify a server section.

## Runtime update — 2026-12-11 18:18 IST

The owner enabled Docker Desktop's Ubuntu integration after the earlier read-only check. `wsl -d Ubuntu -- docker version` now reports Docker Desktop Engine 29.10.1, and Containerlab reports 0.83.0. The earlier statement that Docker was unavailable inside Ubuntu is superseded. However, [Containerlab's official Windows/WSL guide](https://containerlab.dev/windows/) says the distro used as the Containerlab host should not use Docker Desktop integration; Containerlab needs a Linux Docker Engine alongside it for host-side network link operations. The topology passes `containerlab deploy --dry-run`, but no lab containers were started.

Preflight found the original management subnet `172.31.255.0/24` overlapped the existing Docker network `172.31.0.0/16`. The topology now uses `10.255.255.0/24`, disables external management access and bridge masquerading, and pins the FRR and Python images by verified digest. A native Ubuntu WSL Docker Engine installation/start and disabling Desktop integration for Ubuntu only was approved by the owner. The Desktop UI toggle is pending because applying it may interrupt the 42 currently running Docker Desktop containers. Full preflight output: `docs/qa/evidence/2026-12-11-runtime/containerlab-preflight.txt`.
3. Run `containerlab version` and deploy a trivial topology.
4. Then run `network-lab/scripts/deploy.sh` and `network-lab/scripts/healthcheck.sh`.
No system setting was changed by this audit.

## Research access
Web access is available (Maven Central, start.spring.io and documentation were reachable). Any source that could not be fetched is noted in `docs/research/REFERENCES.md`.

## Superseding runtime update — 2026-12-11 18:26 IST

Ubuntu 26.04 has systemd active. `/usr/bin/docker` resolves to Docker Desktop's mounted CLI, `/var/run/docker.sock` is the Desktop integration socket, and no `docker-ce`, `docker.io`, or `containerd.io` packages are installed. Docker Desktop currently has 42 running containers. Containerlab 0.83.0 dry-run succeeds, but actual deployment must wait for a separate native Ubuntu Engine. The owner approved installation and disabling integration for Ubuntu only. The native-app CUA pipe is unavailable, so the owner must toggle Docker Desktop → Settings → Resources → WSL Integration → Ubuntu off and Apply during a safe window; applying may interrupt Desktop containers. No setting/package change has yet been made. Official Docker Engine installation research: https://docs.docker.com/engine/install/ubuntu/ (Ubuntu 26.04 supported; signed apt repository path). Official Containerlab WSL guidance: https://containerlab.dev/windows/.
