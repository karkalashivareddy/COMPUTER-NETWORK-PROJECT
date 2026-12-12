# ADR 0001: Recovery stays fail-closed without an isolated control adapter

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The backend has no authenticated lab-side control adapter or independently attested recovery verifier. Giving the public application host Docker access or letting requests supply commands or targets would cross the project’s isolation boundary.

## Decision

Until a narrow lab-side adapter exists, the backend exposes no executable recovery actions and rejects unsupported proposals before persistence. Any future adapter must use typed allowlisted operations against declared lab resources, check approvals and current topology, bound execution and cleanup, and return evidence that an independent probe can verify. An action response alone cannot mark an incident recovered.

## Consequences

The current product cannot execute recovery and does not claim live recovery. This preserves a safe boundary while the live lab is unavailable. The capability boundary is covered by `RecoveryServiceCapabilitiesTest`; end-to-end execution remains blocked under NS-006/G07.
