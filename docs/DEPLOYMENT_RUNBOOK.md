# Local deployment runbook

## Supported scope

The repository currently documents a single-node local Compose deployment. It is not a verified public production deployment. Use Docker Compose with a Linux container engine. On Windows, the web and API host bindings are intended to be loopback-only.

## Configure and start

- Inspect existing containers and port use first. This repository may share a machine with other applications.
- Copy `.env.example` to `.env`; set separate non-empty Neo4j and ClickHouse passwords. Leave development seed off by default.
- For a local demo only, opt in to seeding with a unique bootstrap password. Do not place credentials in Git or logs.
- Run `docker compose --profile core up -d --build` and `docker compose --profile core ps`.
- Check the public site at `http://127.0.0.1:15180/`; API at `http://127.0.0.1:18088/actuator/health/readiness`. The ML service has no published host port.
- Compose `core` selects services; use `SPRING_PROFILES_ACTIVE=prod` for the application's production credential validation. A production TLS/remote ingress configuration is not supplied here.

## Stop safely

Use `docker compose --profile core stop` for a reversible pause or `docker compose --profile core down` to remove this project's containers/network while retaining named volumes. Never use `down -v`, `docker system prune`, or delete project volumes as a routine shutdown. Confirm Compose project labels before stopping anything; the existing `netsentinel` stack was intentionally left untouched during this work.

## Health and degraded operation

- ML readiness should fail with HTTP 503 until the manifest-verified model bundle is available.
- Lab execution is unavailable unless an owner-authorized isolated lab and supported adapter are present. The backend currently fails closed.
- Replay remains explicitly `REPLAY` / `SIMULATED_OFFLINE`; do not change its label.

## Backup and restore

Automated backup/restore scripts and an isolated restore exercise have not been verified. Do not treat copying a live database directory or a successful dump command as a tested backup. Until a documented tool is implemented and restoration is proven against disposable instances, preserve the named volumes and make no RPO/RTO claim.

## Live lab on Windows/WSL

Containerlab 0.83.0 is present inside Ubuntu WSL, and its Docker CLI reaches Docker Desktop Engine 29.10.1. The [official Containerlab Windows guide](https://containerlab.dev/windows/) says the WSL distro used as the lab host should not use Docker Desktop integration; Containerlab needs a Linux Docker Engine running alongside it for host-side network link operations. Do not deploy through the Desktop integration. The owner approved installing/starting a separate Ubuntu WSL Docker Engine and disabling Desktop integration for Ubuntu only, and said they would perform the UI toggle; completion is not yet confirmed. Desktop had 42 running containers at the pre-toggle check, so preserve them. After the owner confirms the setting, verify Docker is no longer Desktop-backed, then install the signed Ubuntu Engine packages. Before deploying, rerun `containerlab deploy --dry-run -t network-lab/topologies/netsentinel-lab.clab.yml`, verify image digests and the local-only management network, then use only the declared lab topology and allowlisted scenarios.
