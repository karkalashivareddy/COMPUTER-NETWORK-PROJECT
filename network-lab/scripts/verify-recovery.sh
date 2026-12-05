#!/usr/bin/env bash
# Verify that a lab fault has actually recovered.
#
# Usage: ./verify-recovery.sh [scenario]
#
# Runs an independent probe from client-1. Exit code 0 means the probe found
# DNS + HTTP reachability; any other result is a real failure, not a warning.
set -euo pipefail

SCENARIO="${1:-unspecified}"
PREFIX="clab-netsentinel-lab"
EVIDENCE_DIR="${EVIDENCE_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/evidence}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
OUT="${EVIDENCE_DIR}/recovery-${SCENARIO}-${STAMP}.json"

mkdir -p "${EVIDENCE_DIR}"

if ! docker inspect "${PREFIX}-client-1" >/dev/null 2>&1; then
  echo "lab is not running: ${PREFIX}-client-1 not found" >&2
  exit 1
fi

RESULT="$(docker exec "${PREFIX}-client-1" python3 /opt/lab/probe.py)"
printf '%s\n' "${RESULT}" > "${OUT}"

python3 - "${OUT}" <<'PY'
import json
import sys

path = sys.argv[1]
with open(path, encoding="utf-8") as handle:
    data = json.load(handle)

dns_ok = bool(data.get("dns", {}).get("ok"))
http_ok = bool(data.get("http", {}).get("ok"))
loss = data.get("tcp", {}).get("loss_pct")

verdict = "PASS" if dns_ok and http_ok else "FAIL"
print(f"probe verdict: {verdict}")
print(f"  dns_ok={dns_ok} http_ok={http_ok} tcp_loss_pct={loss}")
print(f"  evidence written to {path}")
if verdict != "PASS":
    raise SystemExit(1)
PY
