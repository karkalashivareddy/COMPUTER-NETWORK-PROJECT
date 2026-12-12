#!/usr/bin/env bash
# Collect bounded, scenario-aware recovery evidence from the declared lab.
# Usage: ./verify-recovery.sh <scenario>
set -euo pipefail

SCENARIO="${1:-}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOPO="${ROOT}/topologies/netsentinel-lab.clab.yml"
PREFIX="clab-netsentinel-lab"
case "${SCENARIO}" in
  link-failure|packet-loss|high-latency|dns-failure|congestion) ;;
  *) echo "unsupported scenario id" >&2; exit 2 ;;
esac

EVIDENCE_ROOT="${ROOT}/evidence/recovery"
mkdir -p "${EVIDENCE_ROOT}"
EVIDENCE_ROOT="$(realpath "${EVIDENCE_ROOT}")"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
OUT="${EVIDENCE_ROOT}/recovery-${SCENARIO}-${STAMP}.json"

for node in edge-r1 core-r1 core-r2 access-r1 access-r2 dns-srv web-srv client-1 client-2 traffic-gen; do
  running="$(docker inspect --format '{{.State.Running}}' "${PREFIX}-${node}" 2>/dev/null || true)"
  if [[ "${running}" != "true" ]]; then
    echo "lab attestation failed: ${node} is not running" >&2
    exit 1
  fi
done
containerlab inspect -t "${TOPO}" --format json >/dev/null

LINK_STATE="not_checked"
if [[ "${SCENARIO}" == "link-failure" ]]; then
  LINK_STATE="$(docker exec "${PREFIX}-access-r2" sh -c 'cat /sys/class/net/eth1/operstate')"
fi
RESULT="$(docker exec "${PREFIX}-client-1" python3 /opt/lab/probe.py)"

set +e
PROBE_RESULT="${RESULT}" python3 - "${SCENARIO}" "${LINK_STATE}" "${OUT}" <<'PY'
import json
import os
import sys
from datetime import datetime, timezone

scenario, link_state, output_path = sys.argv[1:]
probe = json.loads(os.environ["PROBE_RESULT"])
dns_ok = bool(probe.get("dns", {}).get("ok"))
http_ok = bool(probe.get("http", {}).get("ok"))

if scenario == "link-failure":
    verified = link_state == "up" and dns_ok and http_ok
    reason = "access-r2 eth1 is up and independent DNS/HTTP probes succeeded" if verified else "link or independent service probe did not recover"
elif scenario == "dns-failure":
    verified = dns_ok and http_ok
    reason = "DNS resolved the declared web address and direct HTTP probe succeeded" if verified else "DNS resolution or direct HTTP probe did not recover"
else:
    verified = False
    reason = "independent before/after packet-loss or latency baseline is not recorded by this probe; verification is unavailable"

status = "PASS" if verified else ("INSUFFICIENT_EVIDENCE" if scenario not in {"link-failure", "dns-failure"} else "FAIL")
report = {
    "scenario": scenario,
    "mode": "LIVE",
    "provenance": "containerlab",
    "observedAt": datetime.now(timezone.utc).isoformat(),
    "status": status,
    "reason": reason,
    "checks": {"access_r2_eth1_operstate": link_state, "dns_ok": dns_ok, "http_ok": http_ok},
    "probe": probe,
}
with open(output_path, "w", encoding="utf-8") as destination:
    json.dump(report, destination, indent=2, sort_keys=True)
    destination.write("\n")
print(f"recovery verification: {status}")
print(f"  {reason}")
print(f"  evidence written to {output_path}")
raise SystemExit(0 if status == "PASS" else (2 if status == "INSUFFICIENT_EVIDENCE" else 1))
PY
STATUS=$?
set -e
exit "${STATUS}"
