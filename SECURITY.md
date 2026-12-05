# Security policy

## Supported scope
NetSentinel AI is a laboratory and academic platform. It must only be connected to networks you own or are explicitly authorized to test.

## Reporting
Do not open a public issue containing credentials, private telemetry, packet payloads or exploit details. Report privately to the repository owner.

## Default controls
- Development seed accounts are disabled unless `NETSENTINEL_DEV_SEED=true`.
- Database ports bind to loopback in the supplied Compose configuration.
- Chaos/recovery actions are allowlisted and require an authenticated operator/admin role.
- Live laboratory control is disabled by default and must never expose a Docker socket to the browser.
- Log and configuration content is treated as untrusted input, including for the copilot.
- Model artifacts are loaded only from a controlled local artifact directory; user uploads are not deserialized.

## Known residual risks
The offline replay dataset is explicitly SIMULATED. It is not evidence of live network behavior. See `docs/implementation/KNOWN_LIMITATIONS.md`.
