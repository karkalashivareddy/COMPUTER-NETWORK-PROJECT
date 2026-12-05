#!/usr/bin/env bash
# Collect a LIVE evidence bundle for one scenario.
#
# Usage: sudo ./collect-evidence.sh <scenario> <experiment-id>
#
# Writes evidence/<experiment-id>/ containing:
#   meta.json          scenario, timestamps, mode=LIVE, tool versions
#   containers.json    containerlab inspect output
#   routes.txt         routing tables from every router
#   probe.json         independent client probe
#
# This bundle is only produced by a real running lab. It is never generated
# from replay data and the backend does not create it automatically.
set -euo pipefail

SCENARIO="${1:?usage: collect-evidence.sh <scenario> <experiment-id>}"
EXPERIMENT="${2:?usage: collect-evidence.sh <scenario> <experiment-id>}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOPO="${ROOT}/topologies/netsentinel-lab.clab.yml"
PREFIX="clab-netsentinel-lab"
OUT="${ROOT}/../evidence/${EXPERIMENT}"

mkdir -p "${OUT}"

{
  echo "{"
  printf '  "experimentId": "%s",\n' "${EXPERIMENT}"
  printf '  "scenario": "%s",\n' "${SCENARIO}"
  printf '  "mode": "LIVE",\n'
  printf '  "collectedAt": "%s",\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  printf '  "containerlabVersion": "%s",\n' "$(containerlab version 2>/dev/null | head -n1 | sed 's/"/\\"/g')"
  printf '  "dockerVersion": "%s"\n' "$(docker version --format '{{.Server.Version}}' 2>/dev/null)"
  echo "}"
} > "${OUT}/meta.json"

containerlab inspect -t "${TOPO}" --format json > "${OUT}/containers.json" 2>/dev/null || \
  containerlab inspect -t "${TOPO}" > "${OUT}/containers.txt"

: > "${OUT}/routes.txt"
for router in edge-r1 core-r1 core-r2 access-r1 access-r2; do
  {
    echo "==== ${router} ===="
    docker exec "${PREFIX}-${router}" vtysh -c 'show ip route' || true
    echo
  } >> "${OUT}/routes.txt"
done

if docker inspect "${PREFIX}-client-1" >/dev/null 2>&1; then
  docker exec "${PREFIX}-client-1" python3 /opt/lab/probe.py > "${OUT}/probe.json"
fi

echo "LIVE evidence bundle written to ${OUT}"
echo "Do not relabel these records as REPLAY or SIMULATED; keep provenance intact."
