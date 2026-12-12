# Release notes — local candidate, 2026-12-11

This is an uncommitted local candidate based on `163b8e68380536585e2e2a66244750c20563769a`. It has not been pushed, merged, deployed or declared release-ready.

## Included work

- Added a public Signal Atlas landing page with a declared-topology diagram and clear non-live labeling; retained console pages and moved the overview route to `/overview`.
- Removed login prefill, guarded the internal post-login return path, and lazy-loaded route views.
- Added reproducible local ML artifact preparation, version/hash manifest validation, accurate readiness failure status and invalid-artifact tests.
- Required explicit DB passwords in Compose, defaulted development seeding off, removed the public ML port/proxy, and bound the web host port to loopback.
- Added Nginx security headers and SSE streaming proxy settings.
- Guarded incident resolution with independent recovery evidence; made seed account creation create-only; bounded and normalized the in-memory login limiter.
- Flattened backend settings to match the declared configuration prefix and added production credential validation.
- Hardened lab evidence ID/path checks and honest recovery verification; fixed DNS probe success criteria and added four probe tests.
- Added current release checkpoint, defect register, research notes, model/data documentation, and landing screenshots.

## Verification still required

Full backend suite result, Docker image build/inference, isolated end-to-end stack, full browser and accessibility review, lab deployment, all live scenarios, backend recovery adapter, CI/security scanning, performance and backup/restore are not established by these notes. See `FINAL_VERIFICATION_REPORT.md` and `docs/planning/RELEASE_EXECUTION.json`.