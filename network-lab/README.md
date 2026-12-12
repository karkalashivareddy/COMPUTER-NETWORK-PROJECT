# NetSentinel AI network lab

An isolated Containerlab topology with 5 FRR routers and 5 Linux hosts. It is
the source of *live* network evidence. The Neo4j seed in
`apps/backend/src/main/java/ai/netsentinel/backend/graph/GraphInitializer.java`
declares the same addressing so the graph and the lab stay aligned.

> **Status in this environment: BLOCKED.** Containerlab is installed and the
> Ubuntu WSL Docker CLI reaches Docker Desktop, but Containerlab's official
> Windows instructions require a Docker Engine running inside the target WSL
> distro alongside Containerlab. The lab has not been deployed. Do not mark
> live verification passed until the supported host setup is active and actual
> runtime evidence is collected.


## Current execution status (2026-12-11)

Containerlab 0.83.0 is installed in Ubuntu WSL and Docker Desktop Engine 29.10.1 is reachable from its CLI. The official Containerlab Windows guide says the target WSL distro must use a Linux Docker Engine alongside Containerlab rather than Docker Desktop integration; therefore CLI connectivity alone is not enough for the host-side network-link operations. The lab has not been deployed. No runtime observation, probe, scenario, recovery, or live telemetry has been collected. The scenario YAML documents expected evidence; the repository does not yet include a running collector pipeline that emits those measurements to ClickHouse/Neo4j.

The evidence script accepts only the five declared scenario IDs and a bounded safe experiment identifier, verifies all ten fixed lab containers, collects routes/probes, and writes `mode=LIVE` metadata only after successful collection. Recovery verification now checks the declared link/DNS outcomes; packet-loss, latency and congestion return `INSUFFICIENT_EVIDENCE` because the current probe does not record an experiment-bound before/after baseline. These script changes have syntax checks pending and have not been exercised against a running lab.
## Topology

```
                    +---------+
                    | edge-r1 |
                    +----+----+
                  eth1/  \eth2
                      /    \
              +------+      +------+
              |core-r1|------|core-r2|
              +---+---+ eth3 +---+---+
              eth2|             |eth2
            +-----+---+     +---+-----+
            |access-r1|     |access-r2|
            +--+---+--+     +-+--+--+-+
          eth2|   |eth3   eth2|  |  |eth4
         +----+   +----+      |  |  +--------+
         |dns |   |web |      |  |           |
         |srv |   |srv |  client client  traffic-gen
         +----+   +----+      -1     -2
```

| Device | Role | Address |
| --- | --- | --- |
| edge-r1 | FRR router | 10.10.1.1, 10.10.2.1 |
| core-r1 | FRR router | 10.10.1.2, 10.10.3.1, 10.10.5.1 |
| core-r2 | FRR router | 10.10.2.2, 10.10.4.1, 10.10.5.2 |
| access-r1 | FRR router | 10.10.3.2, 10.10.20.1, 10.10.20.2 |
| access-r2 | FRR router | 10.10.4.2, 10.10.30.1, 10.10.30.2, 10.10.30.3 |
| dns-srv | DNS responder | 10.10.20.10 |
| web-srv | HTTP service | 10.10.20.20 |
| client-1 | Probe client | 10.10.30.11 |
| client-2 | Probe client | 10.10.30.12 |
| traffic-gen | Traffic generator | 10.10.30.50 |

Routing: OSPF area 0 on the routers, dual static defaults on edge-r1. The DNS
responder and HTTP server are real processes, not mocked endpoints.

## Requirements

- Supported Linux host, or Windows WSL2 running a Linux Docker Engine alongside Containerlab (see the [official Containerlab Windows/WSL guide](https://containerlab.dev/windows/)); do not route Containerlab through Docker Desktop's WSL integration
- Docker Engine reachable from the shell
- [Containerlab](https://containerlab.dev/install/) 0.6x+
- Root (or sudo) for container management and `tc`/link operations
- Registry access during initial image preparation: FRRouting release image on
  Quay.io and Python's official image on Docker Hub. The topology pins both
  image digests for reproducible pulls.

## Commands

Run from a shell on the lab host:

```bash
# Deploy (pulls images on first run)
sudo ./network-lab/scripts/deploy.sh

# Inject one allowlisted fault
sudo ./network-lab/scripts/inject-fault.sh link-failure

# Restore the fault
sudo ./network-lab/scripts/recover.sh link-failure

# Independent probe from client-1
./network-lab/scripts/verify-recovery.sh link-failure

# Collect a LIVE evidence bundle
sudo ./network-lab/scripts/collect-evidence.sh link-failure exp-2026-001

# Destroy
sudo ./network-lab/scripts/destroy.sh
```

Useful manual checks:

```bash
docker exec clab-netsentinel-lab-core-r1 vtysh -c 'show ip ospf neighbor'
docker exec clab-netsentinel-lab-core-r1 vtysh -c 'show ip route'
docker exec clab-netsentinel-lab-client-1 ping -c 3 10.10.20.20   # if iputils installed
docker exec clab-netsentinel-lab-client-1 python3 /opt/lab/probe.py
```

## Scenarios

| File | Fault class | Target | Injection |
| --- | --- | --- | --- |
| `scenarios/link-failure.yaml` | link_failure | access-r2 eth1 | link down |
| `scenarios/packet-loss.yaml` | packet_loss | core-r1 eth2 | 20% netem loss |
| `scenarios/high-latency.yaml` | high_latency | core-r2 eth2 | 180ms netem delay |
| `scenarios/dns-failure.yaml` | dns_failure | dns-srv | stop responder |
| `scenarios/congestion.yaml` | congestion | access-r2 eth4 | 1mbit tbf |

The inject/recover scripts are allowlisted by scenario id. They never accept a
container name, interface, rate or command from the caller.

The management subnet is `10.255.255.0/24`, selected after checking current
Docker network ranges. `external-access: false` and disabled bridge IP
masquerading keep lab nodes from reaching external networks through the
management interface. The data plane uses only the declared `10.10.0.0/16`
lab addresses.

## Evidence rules

- Only records emitted while the lab is running, with `mode=LIVE` and
  `provenance=containerlab`, count as live evidence.
- Replayed dataset records are `REPLAY` with `provenance=SIMULATED_OFFLINE`.
- `collect-evidence.sh` writes factual output (routes, probe JSON, container
  inspect) to `evidence/<experiment-id>/`. Do not hand-edit these files.
- The backend refuses recovery execution until a live control adapter is
  configured. These scripts are operator-run only.

## Safety

- Every address is RFC1918 and confined to the lab bridge.
- No script accepts arbitrary command input.
- `destroy.sh --cleanup` removes only the lab's own containers and volumes.
- Never run the lab inject/recover scripts against production infrastructure.
