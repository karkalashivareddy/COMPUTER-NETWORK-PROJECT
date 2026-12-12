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
case "${SCENARIO}" in
  link-failure|packet-loss|high-latency|dns-failure|congestion) ;;
  *) echo "unsupported scenario id" >&2; exit 2 ;;
esac
if [[ ! "${EXPERIMENT}" =~ ^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$ ]]; then
  echo "experiment id must be 1-64 safe characters" >&2
  exit 2
fi

EVIDENCE_ROOT="${ROOT}/evidence"
mkdir -p "${EVIDENCE_ROOT}"
EVIDENCE_ROOT="$(realpath "${EVIDENCE_ROOT}")"
OUT="$(realpath -m "${EVIDENCE_ROOT}/${EXPERIMENT}")"
case "${OUT}" in
  "${EVIDENCE_ROOT}"/*) ;;
  *) echo "evidence path escapes the lab evidence directory" >&2; exit 2 ;;
esac
mkdir -p "${OUT}"

PREFIX="clab-netsentinel-lab"
for node in edge-r1 core-r1 core-r2 access-r1 access-r2 dns-srv web-srv client-1 client-2 traffic-gen; do
  running="$(docker inspect --format '{{.State.Running}}' "${PREFIX}-${node}" 2>/dev/null || true)"
  if [[ "${running}" != "true" ]]; then
    echo "lab attestation failed: ${node} is not running" >&2
    exit 1
  fi
done

containerlab inspect -t "${TOPO}" --format json > "${OUT}/containers.json"

: > "${OUT}/routes.txt"
for router in edge-r1 core-r1 core-r2 access-r1 access-r2; do
  {
    echo "==== ${router} ===="
    docker exec "${PREFIX}-${router}" vtysh -c 'show ip route'
    echo
  } >> "${OUT}/routes.txt"
done

docker exec "${PREFIX}-client-1" python3 /opt/lab/probe.py > "${OUT}/probe.json"
python3 - "${OUT}/probe.json" <<'PY'
import json, sys
with open(sys.argv[1], encoding="utf-8") as source:
    data = json.load(source)
if not isinstance(data.get("dns"), dict) or not isinstance(data.get("http"), dict) or not isinstance(data.get("tcp"), dict):
    raise SystemExit("probe evidence is incomplete")
PY

# Mark the bundle LIVE only after all fixed lab nodes, route commands, and the
# independent probe have returned parseable evidence.
tmp="${OUT}/meta.json.tmp"
{
  echo "{"
  printf '  "experimentId": "%s",\n' "${EXPERIMENT}"
  printf '  "scenario": "%s",\n' "${SCENARIO}"
  printf '  "mode": "LIVE",\n'
  printf '  "collectedAt": "%s",\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  printf '  "containerlabVersion": "%s",\n' "$(containerlab version 2>/dev/null | head -n1 | sed 's/"/\\"/g')"
  printf '  "dockerVersion": "%s"\n' "$(docker version --format '{{.Server.Version}}')"
  echo "}"
} > "${tmp}"
mv "${tmp}" "${OUT}/meta.json"

echo "LIVE evidence bundle written to ${OUT}"
echo "Do not relabel these records as REPLAY or SIMULATED; keep provenance intact."
