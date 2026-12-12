from __future__ import annotations

import socket
import sys
import unittest
from pathlib import Path

HOST_SCRIPTS = Path(__file__).resolve().parents[1] / "configurations" / "hosts"
sys.path.insert(0, str(HOST_SCRIPTS))

from dns_server import _answer  # noqa: E402
from probe import _dns_answer, _query  # noqa: E402


class DnsProbeTest(unittest.TestCase):
    def test_accepts_only_expected_a_record(self) -> None:
        response = _answer(_query(0x1234, "web.netsentinel.lab"))
        result = _dns_answer(response)
        self.assertTrue(result["ok"])
        self.assertEqual(result["address"], "10.10.20.20")

    def test_nxdomain_is_not_reported_as_success(self) -> None:
        response = _answer(_query(0x1234, "missing.netsentinel.lab"))
        self.assertFalse(_dns_answer(response)["ok"])

    def test_wrong_address_is_not_reported_as_success(self) -> None:
        response = _answer(_query(0x1234, "web.netsentinel.lab"))
        wrong_address = response[:-4] + socket.inet_aton("192.0.2.1")
        self.assertFalse(_dns_answer(wrong_address)["ok"])

    def test_short_reply_is_rejected(self) -> None:
        self.assertFalse(_dns_answer(b"\x00" * 8)["ok"])


class LabIsolationConfigTest(unittest.TestCase):
    def test_management_network_blocks_external_access_and_masquerading(self) -> None:
        topology = (Path(__file__).resolve().parents[1] / "topologies" / "netsentinel-lab.clab.yml").read_text(
            encoding="utf-8"
        )
        self.assertRegex(topology, r"(?m)^  external-access: false$")
        self.assertRegex(topology, r'(?m)^    com\.docker\.network\.bridge\.enable_ip_masquerade: "false"$')
        self.assertRegex(topology, r"(?m)^  ipv4-subnet: 10\.255\.255\.0/24$")
        self.assertEqual(topology.count("quay.io/frrouting/frr:9.1.0@sha256:f310c2ebb3827fa03b9674ee05e70a7d5eef2123bcc3b475eb2ef14dafcb52b4"), 5)
        self.assertEqual(topology.count("python:3.12-alpine@sha256:f78d4aeebc7903c6a445e7480e2d765dc0f67e6d235564e66f1f556172e60612"), 5)

    def test_standard_deploy_does_not_force_reconfigure_existing_lab(self) -> None:
        script = (Path(__file__).resolve().parents[1] / "scripts" / "deploy.sh").read_text(encoding="utf-8")
        self.assertIn('containerlab deploy -t "${TOPO}"', script)
        self.assertNotIn("--reconfigure", script)
        self.assertNotIn('containerlab inspect -t "${TOPO}" || true', script)


if __name__ == "__main__":
    unittest.main()
