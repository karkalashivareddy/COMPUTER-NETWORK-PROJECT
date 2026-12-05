package ai.netsentinel.backend.diagnosis;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.netsentinel.backend.domain.FaultClass;

/** Protocol-aware, deterministic rules. Each signal is traceable to an observation or measurement. */
public class RuleEngine {

    public RuleEvaluation evaluate(List<Map<String, Object>> events, List<Map<String, Object>> metrics) {
        Map<FaultClass, Double> scores = new LinkedHashMap<>();
        Map<FaultClass, List<String>> rationale = new LinkedHashMap<>();
        scores.put(FaultClass.HEALTHY, 0.2);
        rationale.put(FaultClass.HEALTHY, List.of("No abnormal signal is sufficient for a fault diagnosis."));

        int abnormal = 0;
        for (Map<String, Object> event : events) {
            String type = normalizeEventType(str(event.get("eventType")));
            String severity = str(event.get("severity"));
            String device = str(event.get("deviceId"));
            String message = str(event.get("message"));
            String evidence = "[" + type + "] " + abbreviate(message, 180)
                    + (device.isBlank() ? "" : " (device " + device + ")");
            boolean severe = "ERROR".equals(severity) || "CRITICAL".equals(severity);
            switch (type) {
                case "LINK_DOWN" -> {
                    add(scores, rationale, FaultClass.LINK_FAILURE, severe ? 0.32 : 0.25, evidence);
                    abnormal++;
                }
                case "UNREACHABLE" -> {
                    add(scores, rationale, FaultClass.ROUTER_UNAVAILABLE, 0.28, evidence);
                    abnormal++;
                }
                case "DNS_RESOLUTION_FAILED" -> {
                    add(scores, rationale, FaultClass.DNS_FAILURE, 0.38, evidence);
                    abnormal++;
                }
                case "OSPF_NEIGHBOR_DOWN" -> {
                    add(scores, rationale, FaultClass.OSPF_ADJACENCY_FAILURE, 0.30, evidence);
                    abnormal++;
                }
                case "BGP_NEIGHBOR_DOWN" -> {
                    add(scores, rationale, FaultClass.BGP_SESSION_FAILURE, 0.30, evidence);
                    abnormal++;
                }
                case "PACKET_LOSS_OBSERVED" -> {
                    add(scores, rationale, FaultClass.PACKET_LOSS, 0.30, evidence);
                    abnormal++;
                }
                case "LATENCY_OBSERVED" -> {
                    add(scores, rationale, FaultClass.HIGH_LATENCY, 0.26, evidence);
                    abnormal++;
                }
                case "CONGESTION_OBSERVED" -> {
                    add(scores, rationale, FaultClass.CONGESTION, 0.30, evidence);
                    abnormal++;
                }
                case "INTERFACE_FLAPPING" -> {
                    add(scores, rationale, FaultClass.INTERFACE_FLAPPING, 0.25, evidence);
                    abnormal++;
                }
                default -> {
                    if (severe) {
                        abnormal++;
                    }
                }
            }
        }

        for (Map<String, Object> metric : metrics) {
            String name = str(metric.get("metric")).toLowerCase(Locale.ROOT);
            double average = num(metric.get("average"));
            double maximum = num(metric.get("maximum"));
            String evidence = "measurement " + name + " average=" + round(average) + " max=" + round(maximum);
            if (name.contains("loss") && maximum > 1.0) {
                add(scores, rationale, FaultClass.PACKET_LOSS, Math.min(0.55, 0.20 + maximum / 25), evidence);
                abnormal++;
            }
            if (name.contains("latency") && maximum > 100.0) {
                add(scores, rationale, FaultClass.HIGH_LATENCY, Math.min(0.55, 0.20 + maximum / 600), evidence);
                abnormal++;
            }
            if ((name.contains("utilization") || name.contains("congestion")) && maximum > 80.0) {
                add(scores, rationale, FaultClass.CONGESTION, Math.min(0.55, 0.20 + maximum / 250), evidence);
                abnormal++;
            }
        }

        if (events.isEmpty() && metrics.isEmpty()) {
            return new RuleEvaluation(FaultClass.UNKNOWN, 0.0, "UNKNOWN",
                    List.of("No normalized events or measurements were available in the selected window."),
                    scores, rationale, true);
        }
        if (abnormal == 0) {
            return new RuleEvaluation(FaultClass.HEALTHY, 0.55, "HEURISTIC_RULE_SCORE_NOT_CALIBRATED",
                    List.of("No rule-triggering symptom was present in the observation window."),
                    scores, rationale, false);
        }

        Map.Entry<FaultClass, Double> best = scores.entrySet().stream()
                .filter(e -> e.getKey() != FaultClass.HEALTHY)
                .max(Map.Entry.comparingByValue())
                .orElse(Map.of(FaultClass.UNKNOWN, 0.0).entrySet().iterator().next());
        double score = Math.min(0.97, best.getValue());
        FaultClass winner = score < 0.25 ? FaultClass.UNKNOWN : best.getKey();
        List<String> reasons = rationale.getOrDefault(winner, List.of("No stable rule rationale."));
        return new RuleEvaluation(winner, score, "HEURISTIC_RULE_SCORE_NOT_CALIBRATED",
                reasons.stream().limit(8).toList(), scores, rationale, winner == FaultClass.UNKNOWN);
    }

    private void add(Map<FaultClass, Double> scores, Map<FaultClass, List<String>> rationale, FaultClass fault,
            double increment, String evidence) {
        scores.merge(fault, increment, (a, b) -> Math.min(0.97, a + b));
        rationale.computeIfAbsent(fault, k -> new ArrayList<>()).add(evidence);
    }

    public static String explain(FaultClass faultClass, List<String> rationale) {
        String base = switch (faultClass) {
            case LINK_FAILURE -> "Observed interface/link down transitions are consistent with a physical or administrative link failure.";
            case ROUTER_UNAVAILABLE -> "Unreachable-device observations are consistent with a router availability failure.";
            case PACKET_LOSS -> "Packet-loss observations exceed the configured threshold and exceed the configured healthy baseline.";
            case HIGH_LATENCY -> "Round-trip latency observations exceed the configured threshold.";
            case CONGESTION -> "Interface utilization/queue observations are consistent with congestion.";
            case DNS_FAILURE -> "DNS resolution failures are present; this does not by itself prove the wider network is down.";
            case OSPF_ADJACENCY_FAILURE -> "An OSPF adjacency transition is present. This class is not part of the experimentally validated suite.";
            case BGP_SESSION_FAILURE -> "A BGP session transition is present. This class is not part of the experimentally validated suite.";
            case INTERFACE_FLAPPING -> "Repeated interface state transitions are present.";
            case HEALTHY -> "No abnormal rule signal was present in the evaluated window.";
            case UNKNOWN -> "There is insufficient evidence to assign a supported fault class.";
            default -> "Signals are insufficient for a validated diagnosis of this class.";
        };
        return base + (rationale.isEmpty() ? "" : " Evidence: " + String.join(" · ", rationale));
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** Accepts both canonical event types and legacy bare fault labels (e.g. "congestion"). */
    private static String normalizeEventType(String raw) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "CONGESTION" -> "CONGESTION_OBSERVED";
            case "LINK_FAILURE" -> "LINK_DOWN";
            case "ROUTER_UNAVAILABLE", "ROUTER_DOWN" -> "UNREACHABLE";
            case "PACKET_LOSS", "LOSS" -> "PACKET_LOSS_OBSERVED";
            case "HIGH_LATENCY", "LATENCY" -> "LATENCY_OBSERVED";
            case "DNS_FAILURE", "DNS" -> "DNS_RESOLUTION_FAILED";
            case "OSPF_ADJACENCY_FAILURE" -> "OSPF_NEIGHBOR_DOWN";
            case "BGP_SESSION_FAILURE" -> "BGP_NEIGHBOR_DOWN";
            default -> normalized;
        };
    }

    private static double num(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0d;
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static String round(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    public record RuleEvaluation(FaultClass predictedClass, double score, String confidenceSemantics,
            List<String> rationale, Map<FaultClass, Double> scores, Map<FaultClass, List<String>> detailedRationale,
            boolean unknown) {
        public List<Map.Entry<FaultClass, Double>> ranked() {
            return scores.entrySet().stream()
                    .sorted(Comparator.comparingDouble((Map.Entry<FaultClass, Double> e) -> e.getValue()).reversed())
                    .limit(5)
                    .toList();
        }
    }
}
