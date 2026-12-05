#!/usr/bin/env bash
# Inject an allowlisted fault into the lab.
#
# Usage: sudo ./inject-fault.sh <scenario>
#
# Scenarios are an explicit allowlist. This script never accepts arbitrary
# commands, device names or targets, and it is not called by the application.
set -euo pipefail

SCENARIO="${1:-}"
PREFIX="clab-netsentinel-lab"

usage() {
  cat >&2 <<'EOF'
Usage: inject-fault.sh <scenario>

Allowlisted scenarios:
  link-failure    access-r2 eth1 down
  packet-loss     core-r1 eth2 20% loss
  high-latency    core-r2 eth2 180ms delay
  dns-failure     stop dns_server.py on dns-srv
  congestion      access-r2 eth4 tbf 1mbit
EOF
  exit 2
}

if [[ -z "${SCENARIO}" ]]; then usage; fi
if ! command -v docker >/dev/null 2>&1; then
  echo "docker is not installed" >&2
  exit 1
fi

case "${SCENARIO}" in
  link-failure)
    docker exec "${PREFIX}-access-r2" ip link set eth1 down
    ;;
  packet-loss)
    docker exec "${PREFIX}-core-r1" tc qdisc replace dev eth2 root netem loss 20%
    ;;
  high-latency)
    docker exec "${PREFIX}-core-r2" tc qdisc replace dev eth2 root netem delay 180ms 30ms
    ;;
  dns-failure)
    docker exec "${PREFIX}-dns-srv" sh -c 'pkill -f dns_server.py || true'
    ;;
  congestion)
    docker exec "${PREFIX}-access-r2" tc qdisc replace dev eth4 root tbf rate 1mbit burst 32kbit latency 400ms
    ;;
  *)
    usage
    ;;
esac

echo "[LIVE] injected scenario=${SCENARIO} at $(date -u +%Y-%m-%dT%H:%M:%SZ)"
echo "Evidence is only LIVE if the telemetry pipeline records mode=LIVE for this window."
