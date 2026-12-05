# Contributing

1. Read `AGENTS.md`, `docs/planning/MASTER_IMPLEMENTATION_PLAN.md` and the acceptance matrix.
2. Work in dependency order and implement vertical slices, not decorative pages.
3. Add evidence to the relevant acceptance row. A build or HTTP 200 is not end-to-end evidence.
4. Never weaken or delete a failing test to obtain a green report. Record blockers honestly.
5. Run the local verification commands before proposing a change.

## Branching and commits
`main` is the integration branch. Use focused commits with a clear scope. Do not force-push or rewrite shared history. Do not push or release without authorization.

## Data safety
Preserve existing Docker volumes and user files. Use isolated test volumes. Do not run destructive Docker pruning or `docker compose down -v` against shared environments.
