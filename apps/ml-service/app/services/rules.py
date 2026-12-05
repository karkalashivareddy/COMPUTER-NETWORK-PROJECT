from __future__ import annotations

from dataclasses import dataclass

from app.schemas.contracts import EvidenceItem, TopologyContext


@dataclass
class RuleResult:
    scores: dict[str, float]
    evidence: list[EvidenceItem]
    contradictions: list[str]


def apply_rules(features: dict[str, float], log_text: str, recent_events: list[str], topology: TopologyContext) -> RuleResult:
    scores = {k: 0.0 for k in ["healthy", "link_failure", "router_unavailable", "packet_loss", "high_latency", "dns_failure", "congestion"]}
    evidence: list[EvidenceItem] = []
    contradictions: list[str] = []
    text = f"{log_text} {' '.join(recent_events)}".lower()

    link_down = features.get("link_down_count", 0) > 0 or "link down" in text or "interface down" in text
    neighbor_loss = features.get("neighbor_loss_count", 0) > 0 or "neighbor lost" in text or "adjacency lost" in text
    high_loss = features.get("packet_loss_pct", 0) >= 10 or features.get("timeout_count", 0) >= 3
    high_latency = features.get("latency_ms_p95", 0) >= 150 or "latency" in text and "high" in text
    dns_fail = features.get("dns_failure_rate", 0) >= 0.2 or "dns" in text and ("fail" in text or "nxdomain" in text or "timeout" in text)
    congestion = features.get("queue_depth_pct", 0) >= 80 or ("queue full" in text or "congestion" in text or "bufferbloat" in text)
    router_unavail = features.get("availability_pct", 100) <= 40 or "router unreachable" in text or "device unreachable" in text or "no route to host" in text

    if link_down:
        scores["link_failure"] += 0.45
        evidence.append(EvidenceItem(type="rule", source="protocol_rule", detail="Link-down signal detected (interface/link state or logs).", weight=0.45))
    if neighbor_loss:
        scores["link_failure"] += 0.25
        scores["router_unavailable"] += 0.10
        evidence.append(EvidenceItem(type="rule", source="protocol_rule", detail="Routing neighbor/adjacency loss detected.", weight=0.25))
    if router_unavail:
        scores["router_unavailable"] += 0.55
        evidence.append(EvidenceItem(type="rule", source="availability_rule", detail="Router/device unreachability or low availability detected.", weight=0.55))
    if high_loss:
        scores["packet_loss"] += 0.5
        evidence.append(EvidenceItem(type="rule", source="telemetry_rule", detail="High packet loss or timeout count detected.", weight=0.5))
    if high_latency:
        scores["high_latency"] += 0.45
        evidence.append(EvidenceItem(type="rule", source="telemetry_rule", detail="High latency signal detected.", weight=0.45))
    if dns_fail:
        scores["dns_failure"] += 0.6
        evidence.append(EvidenceItem(type="rule", source="dns_rule", detail="DNS failure/timeout/NXDOMAIN signal detected.", weight=0.6))
    if congestion:
        scores["congestion"] += 0.5
        evidence.append(EvidenceItem(type="rule", source="telemetry_rule", detail="Queue/congestion signal detected.", weight=0.5))

    # Topology context can strengthen/contradict
    if topology.affected_links and (link_down or neighbor_loss):
        scores["link_failure"] += 0.1
        evidence.append(EvidenceItem(type="topology", source="topology_context", detail=f"Affected links reported: {', '.join(topology.affected_links[:5])}", weight=0.1))
    if topology.affected_nodes and router_unavail:
        scores["router_unavailable"] += 0.1
        evidence.append(EvidenceItem(type="topology", source="topology_context", detail=f"Affected nodes reported: {', '.join(topology.affected_nodes[:5])}", weight=0.1))

    # healthy when no strong fault signals
    strong = sum(1 for k, v in scores.items() if k != "healthy" and v >= 0.35)
    if strong == 0 and features.get("availability_pct", 100) >= 99 and features.get("packet_loss_pct", 0) < 1 and features.get("latency_ms_p95", 0) < 80:
        scores["healthy"] += 0.7
        evidence.append(EvidenceItem(type="rule", source="healthy_rule", detail="No strong fault signals; availability/latency/loss within healthy range.", weight=0.7))

    # contradictions
    if scores["dns_failure"] >= 0.5 and not dns_fail:
        contradictions.append("DNS predicted but no DNS telemetry/log evidence present.")
    if scores["link_failure"] >= 0.4 and features.get("link_down_count", 0) == 0 and "link down" not in text and not topology.affected_links:
        contradictions.append("Link failure signal weak: no link-down counter/log/topology link evidence.")
    if scores["healthy"] >= 0.5 and strong > 0:
        contradictions.append("Healthy score conflicts with fault signals.")

    for c in contradictions:
        evidence.append(EvidenceItem(type="contradiction", source="rule_engine", detail=c, weight=None))

    # normalize soft cap
    for k in scores:
        scores[k] = min(scores[k], 1.0)
    return RuleResult(scores=scores, evidence=evidence, contradictions=contradictions)
