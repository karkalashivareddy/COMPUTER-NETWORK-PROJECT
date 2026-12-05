#!/usr/bin/env bash
# Recover an allowlisted lab fault.
#
# Usage: sudo ./recover.sh <scenario>
#
# This reverses only the known injections below. It is operator-run; the
# NetSentinel backend does not invoke it and will refuse recovery execution
# unless a live control adapter is explicitly configured.
set -euo pipefail

SCENARIO="${1:-}"
PREFIX="clab-netsentinel-lab"

usage() {
  cat >&2 <<'EOF'
Usage: recover.sh <scenario>

Allowlisted recoveries:
  link-failure    access-r2 eth1 up
  packet-loss     delete qdisc on core-r1 eth2
  high-latency    delete qdisc on core-r2 eth2
  dns-failure     restart dns_server.py on dns-srv
  congestion      delete qdisc on access-r2 eth4
EOF
  exit 2
}

if [[ -z "${SCENARIO}" ]]; then usage; fi

case "${SCENARIO}" in
  link-failure)
    docker exec "${PREFIX}-access-r2" ip link set eth1 up
    ;;
  packet-loss)
    docker exec "${PREFIX}-core-r1" sh -c 'tc qdisc del dev eth2 root 2>/dev/null || true'
    ;;
  high-latency)
    docker exec "${PREFIX}-core-r2" sh -c 'tc qdisc del dev eth2 root 2>/dev/null || true'
    ;;
  dns-failure)
    docker exec "${PREFIX}-dns-srv" sh -c 'nohup python3 /opt/lab/dns_server.py >/var/log/lab-dns.log 2>&1 &'
    ;;
  congestion)
    docker exec "${PREFIX}-access-r2" sh -c 'tc qdisc del dev eth4 root 2>/dev/null || true'
    ;;
  *)
    usage
    ;;
esac

echo "[LIVE] recovered scenario=${SCENARIO} at $(date -u +%Y-%m-%dT%H:%M:%SZ)"
echo "Run verify-recovery.sh and record the probe output as verification evidence."
