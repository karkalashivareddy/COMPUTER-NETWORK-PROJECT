#!/usr/bin/env bash
# Deploy the NetSentinel lab with Containerlab.
# Requires a Linux host (or WSL2) with Docker and containerlab installed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOPO="${ROOT}/topologies/netsentinel-lab.clab.yml"

if ! command -v containerlab >/dev/null 2>&1; then
  echo "containerlab is not installed; see https://containerlab.dev/install/" >&2
  exit 1
fi
if ! docker info >/dev/null 2>&1; then
  echo "docker is not reachable from this shell" >&2
  exit 1
fi
if [[ ! -f "${TOPO}" ]]; then
  echo "topology not found: ${TOPO}" >&2
  exit 1
fi

echo "Deploying ${TOPO}"
containerlab deploy -t "${TOPO}"

echo
echo "Waiting for OSPF to converge..."
sleep 15

echo
echo "Node status:"
containerlab inspect -t "${TOPO}"

echo
echo "Containerlab returned node status. This does not prove protocol or service health."
echo "Any telemetry collected from here is"
echo "LIVE lab evidence ONLY if it is emitted with provenance=containerlab and"
echo "mode=LIVE. Replayed or synthetic records remain REPLAY/SIMULATED."
