# NetSentinel AI demo guide

## Demonstration scope

This guide supports a local demonstration of the public site and explicit offline replay. It does not demonstrate live network telemetry or recovery. The homepage's topology illustration is derived from the checked-in lab configuration and is labeled as not live.

## Start the local stack

1. Check the default loopback ports are free without stopping unrelated services.
2. Copy `.env.example` to `.env` and set distinct, strong database passwords.
3. Keep `NETSENTINEL_LAB_CONTROL_ENABLED=false` and `NETSENTINEL_DEV_SEED=false` unless using an isolated local demo account.
4. To create demo-only users, set `NETSENTINEL_DEV_SEED=true` and a unique `NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD` before first startup. Do not use this seed outside local development.
5. Run `docker compose --profile core up -d --build`, wait for the health checks, then open `http://127.0.0.1:15180/`.
6. Use the public navigation to inspect capabilities, architecture and lab limitations. Sign in to `/login` only if a local seed or separately provisioned account exists.

## Offline replay

Replay records are generated and labeled `REPLAY` / `SIMULATED_OFFLINE`. Inspect the current arguments first with `python scripts/replay_simulated_telemetry.py --help`; use only the documented replay command. Confirm the UI still shows the replay mode and source. Do not describe generated events as live observations.

## Suggested walkthrough

1. Explain the question: whether topology and measured telemetry improve diagnosis over logs-only.
2. Show the homepage topology diagram and point out its `DECLARED` / `NOT A LIVE STATUS VIEW` labels.
3. Sign in only to an isolated local test stack. Show the current mode/provenance before interpreting any counts or events.
4. Trace one persisted replay observation through the telemetry/diagnosis/incident UI only if the current API and database contain it.
5. Explain that recovery is fail-closed without a lab control adapter and that a proposal or command is not verification.
6. Show the model card and generated dataset limitations; do not claim generalization from synthetic scores.

## Fallback

If services or data are unavailable, use the public architecture explanation and say the console is offline/degraded. Do not populate missing screens with sample metrics. There is no verified live demo checklist yet.