# Recovery adapters (operator scripts)

The scripts in `network-lab/scripts/` are the only supported recovery path in
this build. They are bounded, allowlisted, and run by an operator with root on
the lab host.

The Java backend does **not** invoke them. `RecoveryService` refuses execution
unless a live control adapter is configured, and it records the refusal as a
FAILED action rather than claiming success. Verification of a recovery requires
independent probe evidence (`verify-recovery.sh`), not the intent to recover.

Allowlisted recoveries:

- `link-failure` – restore access-r2 eth1
- `packet-loss` – delete the netem qdisc on core-r1 eth2
- `high-latency` – delete the netem qdisc on core-r2 eth2
- `dns-failure` – restart the DNS responder
- `congestion` – delete the tbf qdisc on access-r2 eth4

If live lab execution is unavailable, recovery remains BLOCKED. Do not present
replay or simulated data as recovery proof.
