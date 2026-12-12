"""Authenticated end-to-end smoke test for the NetSentinel backend.

Exercises the public API against a running backend and reports the observed
values. It never fabricates telemetry: every number printed here was returned
by the live API at the time of the run.

Usage: python scripts/smoke_test.py --email <local-operator-email>
Set NETSENTINEL_TEST_PASSWORD or enter it at the secure prompt.
"""

from __future__ import annotations

import argparse
import getpass
import http.cookiejar
import json
import os
import sys
import urllib.error
import urllib.request

FAILURES: list[str] = []


class Client:
    def __init__(self, base_url: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.csrf_header = "X-XSRF-TOKEN"
        self.csrf_token = ""

    def request(self, method: str, path: str, payload: dict | None = None):
        data = json.dumps(payload).encode() if payload is not None else None
        request = urllib.request.Request(self.base_url + path, data=data, method=method)
        request.add_header("Accept", "application/json")
        if data is not None:
            request.add_header("Content-Type", "application/json")
        if self.csrf_token:
            request.add_header(self.csrf_header, self.csrf_token)
        with self.opener.open(request, timeout=60) as response:
            body = response.read().decode()
            content_type = response.headers.get("Content-Type", "")
            if "application/json" in content_type and body:
                return json.loads(body)
            return body

    def get(self, path: str):
        return self.request("GET", path)

    def post(self, path: str, payload: dict | None = None):
        return self.request("POST", path, payload if payload is not None else {})

    def login(self, email: str, password: str) -> None:
        csrf = self.request("GET", "/api/v1/auth/csrf")
        self.csrf_header = csrf.get("headerName", self.csrf_header)
        self.csrf_token = csrf.get("token", "")
        session = self.request("POST", "/api/v1/auth/login", {"email": email, "password": password})
        if not session.get("authenticated"):
            raise RuntimeError(f"login failed: {session}")


def check(name: str, fn) -> object:
    try:
        value = fn()
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode(errors="replace")[:400]
        FAILURES.append(f"{name}: HTTP {exc.code} {detail}")
        print(f"FAIL {name}: HTTP {exc.code} {detail}")
        return None
    except Exception as exc:  # noqa: BLE001 - report any failure
        FAILURES.append(f"{name}: {exc}")
        print(f"FAIL {name}: {exc}")
        return None
    print(f"PASS {name}")
    return value


def check_refused(name: str, fn, expected_codes: tuple[int, ...], expected_fragment: str) -> None:
    """Assert that an action is refused with an honest, explicit error."""
    try:
        value = fn()
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode(errors="replace")
        if exc.code in expected_codes and expected_fragment.lower() in detail.lower():
            print(f"PASS {name}: refused with HTTP {exc.code}")
            print(f"     {json.loads(detail).get('message', '')}")
            return
        FAILURES.append(f"{name}: unexpected refusal HTTP {exc.code} {detail[:300]}")
        print(f"FAIL {name}: unexpected refusal HTTP {exc.code} {detail[:300]}")
        return
    FAILURES.append(f"{name}: expected refusal but call succeeded: {value}")
    print(f"FAIL {name}: expected refusal but call succeeded")


def main() -> int:
    parser = argparse.ArgumentParser(description="NetSentinel authenticated smoke test")
    parser.add_argument("--base-url", default="http://127.0.0.1:18088")
    parser.add_argument("--email", required=True)
    args = parser.parse_args()

    password = os.environ.get("NETSENTINEL_TEST_PASSWORD")
    if not password:
        if not sys.stdin.isatty():
            parser.error("set NETSENTINEL_TEST_PASSWORD or run interactively for a secure password prompt")
        password = getpass.getpass("NetSentinel account password: ")

    client = Client(args.base_url)
    client.login(args.email, password)
    print(f"authenticated as {args.email} against {args.base_url}\n")

    health = check("system health", lambda: client.get("/api/v1/system/health"))
    if health:
        deps = health.get("dependencies", {})
        summary = {name: value.get("status") if isinstance(value, dict) else value for name, value in deps.items()}
        print(f"     overall={health.get('status')} deps={summary}")

    csrf_probe = check("csrf session", lambda: client.get("/api/v1/auth/session"))
    if csrf_probe:
        print(f"     authenticated={csrf_probe.get('authenticated')} roles={csrf_probe.get('roles')}")

    summary = check("telemetry summary", lambda: client.get("/api/v1/telemetry/summary?windowMinutes=1440"))
    if summary:
        print(
            "     total={total} errors={errors} linkDown={linkDown} dnsFailures={dnsFailures} "
            "devices={affectedDevices} modes={modes}".format(**summary)
        )

    events = check("telemetry events (REPLAY)", lambda: client.get("/api/v1/telemetry/events?limit=3&mode=REPLAY"))
    if events is not None:
        print(f"     returned={len(events.get('items', []))} total={events.get('total')}")

    topology = check("topology", lambda: client.get("/api/v1/topology"))
    if topology:
        nodes = topology.get("devices", topology.get("nodes", []))
        edges = topology.get("links", topology.get("edges", []))
        print(f"     devices={len(nodes)} links={len(edges)} source={topology.get('source')}")

    devices = check("device inventory", lambda: client.get("/api/v1/devices?size=5"))
    if devices is not None:
        print(f"     total={devices.get('total')} returned={len(devices.get('items', []))}")

    device = check("device detail", lambda: client.get("/api/v1/devices/dev-access-r2"))
    if device:
        print(f"     name={device.get('name')} interfaces={len(device.get('interfaces', []))}")

    configs = check("device configurations", lambda: client.get("/api/v1/devices/dev-access-r2/configurations"))
    if configs is not None:
        print(f"     returned={len(configs)}")

    blast = check("blast radius", lambda: client.get("/api/v1/topology/blast-radius/dev-access-r2"))
    if blast:
        print(f"     affectedDevices={len(blast.get('affectedDevices', []))}")

    rate = check("telemetry rate", lambda: client.get("/api/v1/telemetry/rate?windowMinutes=60"))
    if rate is not None:
        print(f"     buckets={len(rate)}")

    metrics = check("telemetry metrics", lambda: client.get("/api/v1/telemetry/metrics?windowMinutes=60"))
    if metrics is not None:
        print(f"     metrics={len(metrics)}")

    models = check("ML models", lambda: client.get("/api/v1/reports/models"))
    if models:
        registry = models.get("models", {})
        print(
            f"     status={models.get('status')} "
            f"keys={list(registry)[:6] if isinstance(registry, dict) else 'n/a'}"
        )

    diagnosis = check(
        "diagnosis + incident",
        lambda: client.post(
            "/api/v1/diagnoses",
            {"windowMinutes": 1440, "createIncident": True, "experimentId": "sim-offline-v1"},
        ),
    )
    incident_id = None
    if diagnosis:
        incident_id = diagnosis.get("incidentId")
        print(
            f"     mode={diagnosis.get('mode')} class={diagnosis.get('predictedClass')} "
            f"confidence={diagnosis.get('confidence')} unknown={diagnosis.get('unknown')} "
            f"ml={diagnosis.get('ml', {}).get('available')} evidence={len(diagnosis.get('evidence', []))} "
            f"incident={incident_id}"
        )

    incidents = check("incident list", lambda: client.get("/api/v1/incidents?size=5"))
    if incidents is not None:
        items = incidents.get("items", [])
        print(f"     total={incidents.get('total')} returned={len(items)}")

    if incident_id:
        detail = check("incident detail", lambda: client.get(f"/api/v1/incidents/{incident_id}"))
        if detail:
            incident = detail.get("incident", {})
            print(
                f"     status={incident.get('status')} severity={incident.get('severity')} "
                f"hasDiagnosis={bool(detail.get('diagnosis'))} evidence={len(detail.get('evidence', []))} "
                f"warnings={len(detail.get('warnings', []))}"
            )

    actions = check("recovery allowlist", lambda: client.get("/api/v1/recovery/actions"))
    if actions:
        print(f"     allowed={actions.get('allowedActions')}")

    if incident_id:
        proposal = check(
            "recovery proposal",
            lambda: client.post(
                f"/api/v1/recovery/incidents/{incident_id}",
                {
                    "actionType": "INTERFACE_RESTORE",
                    "targetDeviceId": "dev-access-r2",
                    "parameters": {"interfaceName": "eth1"},
                    "rationale": "Smoke test proposal; execution is bounded and requires approval.",
                },
            ),
        )
        if proposal:
            action = proposal.get("action", {})
            recovery_id = action.get("id")
            print(f"     action={recovery_id} status={action.get('status')}")
            if recovery_id:
                approved = check(
                    "recovery approval",
                    lambda: client.post(f"/api/v1/recovery/{recovery_id}/approve", {"note": "smoke test approval"}),
                )
                if approved:
                    print(f"     status={approved.get('action', {}).get('status')}")
                check_refused(
                    "recovery execution honesty",
                    lambda: client.post(f"/api/v1/recovery/{recovery_id}/execute"),
                    (409, 503),
                    "not executed",
                )
                check_refused(
                    "recovery verification honesty",
                    lambda: client.post(f"/api/v1/recovery/{recovery_id}/verify", {"target": "dev-access-r2"}),
                    (409, 503),
                    "requires an EXECUTED action",
                )

    copilot = check("copilot", lambda: client.post("/api/v1/copilot/ask", {"question": "What incidents are open?"}))
    if copilot:
        print(f"     grounded={copilot.get('grounded')} citations={len(copilot.get('citations', []))}")

    audit = check("audit trail", lambda: client.get("/api/v1/admin/audit?limit=5"))
    if audit is not None:
        print(f"     returned={len(audit if isinstance(audit, list) else audit.get('items', []))}")

    check("system overview", lambda: client.get("/api/v1/system/overview"))
    check("reports overview", lambda: client.get("/api/v1/reports/overview"))
    experiments = check("experiment provenance", lambda: client.get("/api/v1/reports/experiments"))
    if experiments:
        rows = experiments.get("experiments", [])
        print(f"     experiments={[(r.get('experimentId'), r.get('modes')) for r in rows]}")
    users = check("admin users", lambda: client.get("/api/v1/admin/users"))
    if users is not None:
        print(f"     users={len(users)}")
    check("event stream status", lambda: client.get("/api/v1/stream/status"))

    print()
    if FAILURES:
        print(f"{len(FAILURES)} failure(s):")
        for failure in FAILURES:
            print(f"  - {failure}")
        return 1
    print("all smoke checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
