#!/usr/bin/env bash
# Destroy the NetSentinel lab.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOPO="${ROOT}/topologies/netsentinel-lab.clab.yml"

if ! command -v containerlab >/dev/null 2>&1; then
  echo "containerlab is not installed" >&2
  exit 1
fi

containerlab destroy -t "${TOPO}" --cleanup
echo "Lab destroyed. Named Docker volumes owned by the lab were removed by --cleanup."
