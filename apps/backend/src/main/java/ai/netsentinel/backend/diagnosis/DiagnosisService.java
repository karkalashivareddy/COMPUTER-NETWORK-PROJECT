package ai.netsentinel.backend.diagnosis;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.domain.FaultClass;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.ml.MlClient;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;
import ai.netsentinel.backend.topology.TopologyDtos;
import ai.netsentinel.backend.topology.TopologyRepository;

@Service
public class DiagnosisService {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisService.class);
    private static final Set<String> SUPPORTED = Set.of("HEALTHY", "LINK_FAILURE", "ROUTER_UNAVAILABLE", "PACKET_LOSS",
            "HIGH_LATENCY", "DNS_FAILURE", "CONGESTION");

    private final TelemetryRepository telemetry;
    private final MlClient ml;
    private final TopologyRepository topology;
    private final IncidentRepository incidents;
    private final ObjectMapper objectMapper;
    private final EventStreamService stream;
    private final AuditService audit;
    private final RuleEngine rules = new RuleEngine();

    public DiagnosisService(TelemetryRepository telemetry, MlClient ml, TopologyRepository topology,
            IncidentRepository incidents, ObjectMapper objectMapper, EventStreamService stream, AuditService audit) {
        this.telemetry = telemetry;
        this.ml = ml;
        this.topology = topology;
        this.incidents = incidents;
        this.objectMapper = objectMapper;
        this.stream = stream;
        this.audit = audit;
    }

    public DiagnosisDtos.DiagnosisResponse diagnose(DiagnosisDtos.DiagnosisRequest request) {
        int window = request.window();
        Instant since = Instant.now().minus(window, ChronoUnit.MINUTES);
        List<Map<String, Object>> events = telemetry.searchEvents(new TelemetryRepository.EventFilters(
                request.deviceId(), null, null, null, null, since, null, null, 500, null, request.experimentId(), 0));
        List<Map<String, Object>> metrics = telemetry.metricSummary(window);

        String mode = modeOf(events, metrics);
        Map<String, Double> features = features(events, metrics);
        MlClient.MlPrediction prediction = null;
        String mlError = null;
        if (!events.isEmpty() || !metrics.isEmpty()) {
            try {
                Map<String, Object> topologyContext = new LinkedHashMap<>();
                topologyContext.put("affected_nodes", distinctDevices(events));
                topologyContext.put("affected_links", List.of());
                topologyContext.put("recent_changes", List.of());
                prediction = ml.predict("episode-" + UUID.randomUUID(), features,
                        events.stream().map(e -> String.valueOf(e.get("eventType")) + ": " + e.get("message"))
                                .limit(100).toList(),
                        topologyContext);
            } catch (RuntimeException ex) {
                mlError = ex.getMessage();
                log.warn("ML inference unavailable; continuing with deterministic rules in DEGRADED mode: {}", ex.getMessage());
            }
        }

        RuleEngine.RuleEvaluation ruleEvaluation = rules.evaluate(events, metrics);
        FaultClass faultClass = fuse(ruleEvaluation, prediction);
        double confidence = fusedConfidence(faultClass, ruleEvaluation, prediction);
        boolean unknown = faultClass == FaultClass.UNKNOWN
                || (!SUPPORTED.contains(faultClass.name()) && ruleEvaluation.predictedClass() == faultClass);
        if (events.isEmpty() && metrics.isEmpty()) {
            unknown = true;
            faultClass = FaultClass.UNKNOWN;
            confidence = 0;
        }

        List<CandidateInternal> rootCauses = rootCandidates(events, faultClass, request.deviceId());
        String rootDeviceId = rootCauses.isEmpty() ? null : rootCauses.getFirst().deviceId();
        List<String> affectedDevices = new ArrayList<>();
        List<String> affectedServices = new ArrayList<>();
        int alternatePaths = 0;
        if (rootDeviceId != null && !rootDeviceId.isBlank()) {
            TopologyDtos.BlastRadius radius = topology.blastRadius(rootDeviceId);
            affectedDevices.addAll(radius.affectedDevices());
            affectedServices.addAll(radius.affectedServices());
            alternatePaths = radius.availableAlternatePaths();
        }

        String explanation = RuleEngine.explain(ruleEvaluation.predictedClass(),
                ruleEvaluation.rationale());
        if (prediction != null) {
            explanation += " ML model " + prediction.modelVersion() + " proposed "
                    + normalizeClass(prediction.predictedClass()).name() + " at score "
                    + Math.round(prediction.confidence() * 100) + " (not a calibrated probability).";
            if (prediction.unknown()) {
                explanation += " The model marked the input as unknown/insufficiently represented.";
            }
        } else {
            explanation += " ML inference was unavailable; this result is rule-only and must be treated as DEGRADED.";
        }

        List<DiagnosisDtos.EvidenceView> evidence = evidence(events, faultClass, true);
        List<DiagnosisDtos.EvidenceView> contradictions = evidence(events, faultClass, false);
        if (contradictions.isEmpty() && alternatePaths > 0 && faultClass == FaultClass.LINK_FAILURE) {
            contradictions.add(new DiagnosisDtos.EvidenceView("ev-topology-alternate-" + UUID.randomUUID(), null,
                    "TOPOLOGY_FACT", "Declared topology contains redundant links; one failed link does not prove total loss of service.",
                    "NEO4J.declared_topology", Instant.now(), false, 0.5, "SIMULATED",
                    "DECLARED_TOPOLOGY_NOT_LIVE_OBSERVATION"));
        }

        List<String> limitations = limitations(mode, events, metrics, prediction, mlError, faultClass);
        String diagnosisId = "diag-" + UUID.randomUUID();
        String incidentId = null;
        if (request.createIncident() && !unknown) {
            String title = request.title() == null || request.title().isBlank()
                    ? faultClass.description() + " suspected" + (rootDeviceId == null ? "" : " near " + deviceLabel(rootDeviceId))
                    : request.title();
            String severity = severityFor(faultClass);
            incidentId = incidents.create(title, explanation, "DIAGNOSED", severity, mode, faultClass.name(),
                    confidence, "HYBRID_TOPO_RULES", AuditService.currentActor(), rootCauses.stream()
                            .map(CandidateInternal::deviceId).filter(id -> id != null && !id.isBlank()).toList());
            incidentId = incidentId == null ? null : incidentId;
            String storedDiagnosisId = incidents.saveDiagnosis(incidentId, new IncidentRepository.DiagnosisRecord(
                    faultClass.name(), confidence, "HEURISTIC_FUSION_SCORE_NOT_CALIBRATED",
                    prediction == null ? "rules-v1" : prediction.modelVersion(),
                    prediction == null ? "RULE_ONLY_TOPOLOGY_AWARE" : "RULES_PLUS_ML_PLUS_TOPOLOGY",
                    explanation, unknown, mode, limitations,
                    rootCauses.stream().map(c -> new IncidentRepository.RootCauseRecord(c.deviceId(), c.deviceName(),
                            c.score(), c.rationale())).toList()));
            diagnosisId = storedDiagnosisId;
            for (DiagnosisDtos.EvidenceView e : evidence) {
                incidents.addEvidence(incidentId, storedDiagnosisId, new IncidentRepository.EvidenceRecord(
                        e.id(), e.eventId(), e.kind(), e.summary(), e.source(), e.observedAt() == null ? Instant.now() : e.observedAt(),
                        Instant.now(), true, e.confidence(), e.mode(), e.freshness(), null));
                telemetry.insertIncidentTimeline(UUID.randomUUID().toString(), incidentId, e.eventId(),
                        e.observedAt() == null ? Instant.now() : e.observedAt(), "EVIDENCE", e.summary(), mode);
            }
            for (DiagnosisDtos.EvidenceView e : contradictions) {
                incidents.addEvidence(incidentId, storedDiagnosisId, new IncidentRepository.EvidenceRecord(
                        e.id(), e.eventId(), e.kind(), e.summary(), e.source(), e.observedAt() == null ? Instant.now() : e.observedAt(),
                        Instant.now(), false, e.confidence(), e.mode(), e.freshness(), null));
            }
            telemetry.insertIncidentTimeline(UUID.randomUUID().toString(), incidentId, null, Instant.now(),
                    "DIAGNOSIS", "Diagnosis " + storedDiagnosisId + " created for " + faultClass.name(), mode);
            stream.publish("incident.created", Map.of("incidentId", incidentId, "faultClass", faultClass.name(),
                    "severity", severity, "mode", mode, "confidence", confidence));
        } else if (request.createIncident() && unknown) {
            throw new ConflictException("Insufficient evidence for an incident. Collect more telemetry or diagnose without creating an incident.");
        }

        String modelVersion = prediction == null ? "rules-v1+topology-v1" : prediction.modelVersion();
        try {
            telemetry.insertPrediction("pred-" + UUID.randomUUID(), modelVersion, incidentId == null ? "" : incidentId,
                    since, Instant.now(), faultClass.name(), confidence, unknown,
                    objectMapper.writeValueAsString(rootCauses),
                    objectMapper.writeValueAsString(evidence.stream().map(DiagnosisDtos.EvidenceView::summary).toList()),
                    objectMapper.writeValueAsString(limitations), mode);
        } catch (RuntimeException ex) {
            log.warn("Prediction audit write to ClickHouse failed: {}", ex.getMessage());
            limitations = new ArrayList<>(limitations);
            limitations.add("Prediction history could not be persisted to ClickHouse: " + ex.getMessage());
        }

        DiagnosisDtos.MlStatus mlStatus = prediction == null
                ? new DiagnosisDtos.MlStatus(false, "rules-v1", mlError == null ? "No observations available." : mlError,
                        "Rules-only degraded diagnosis. No ML result is fabricated.")
                : new DiagnosisDtos.MlStatus(true, prediction.modelVersion(), null,
                        "Model returned " + prediction.predictedClass() + "; score is not a calibrated probability unless model card states calibration.");

        stream.publish("diagnosis.completed", Map.of("diagnosisId", diagnosisId, "incidentId", incidentId == null ? "" : incidentId,
                "predictedClass", faultClass.name(), "confidence", confidence, "mode", mode));
        audit.record("DIAGNOSIS_CREATED", "Diagnosis", diagnosisId, "SUCCESS",
                Map.of("incidentId", incidentId == null ? "" : incidentId, "faultClass", faultClass.name(),
                        "mode", mode, "mlAvailable", prediction != null));

        return new DiagnosisDtos.DiagnosisResponse(diagnosisId, Instant.now(), mode, faultClass.name(),
                faultClass.description(), confidence, "HEURISTIC_FUSION_SCORE_NOT_CALIBRATED", unknown, modelVersion,
                prediction == null ? "RULE_ONLY_TOPOLOGY_AWARE" : "RULES_PLUS_ML_PLUS_TOPOLOGY", explanation,
                rootCauses.stream().map(c -> new DiagnosisDtos.CandidateView(c.deviceId(), c.deviceName(), c.score(),
                        c.rationale(), c.rank())).toList(),
                evidence, contradictions, affectedDevices.stream().limit(50).toList(),
                affectedServices.stream().limit(30).toList(), limitations, "NEO4J_DECLARED_TOPOLOGY", incidentId,
                mlStatus, prediction == null ? Map.of() : prediction.contributions(), features);
    }

    private FaultClass fuse(RuleEngine.RuleEvaluation rules, MlClient.MlPrediction prediction) {
        if (prediction == null) {
            return rules.predictedClass();
        }
        Map<FaultClass, Double> fused = new EnumMap<>(FaultClass.class);
        for (var entry : rules.scores().entrySet()) {
            if (entry.getKey() != FaultClass.HEALTHY) {
                fused.merge(entry.getKey(), entry.getValue() * 0.55, Double::sum);
            }
        }
        FaultClass predicted = normalizeClass(prediction.predictedClass());
        double modelScore = prediction.unknown() ? 0.0 : Math.max(0.05, prediction.confidence()) * 0.60;
        fused.merge(predicted, modelScore, Double::sum);
        for (MlClient.Candidate candidate : prediction.rankedCandidates()) {
            FaultClass cls = normalizeClass(candidate.faultClass());
            fused.merge(cls, Math.max(0.0, candidate.score()) * 0.25, Double::sum);
        }
        if (rules.predictedClass() == FaultClass.UNKNOWN && prediction.unknown()) {
            return FaultClass.UNKNOWN;
        }
        if (rules.score() >= 0.85 && rules.predictedClass() != FaultClass.HEALTHY) {
            return rules.predictedClass();
        }
        return fused.entrySet().stream().filter(e -> e.getKey() != FaultClass.HEALTHY)
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(FaultClass.UNKNOWN);
    }

    private double fusedConfidence(FaultClass faultClass, RuleEngine.RuleEvaluation rules,
            MlClient.MlPrediction prediction) {
        double ruleScore = rules.scores().getOrDefault(faultClass, 0.0);
        double mlScore = prediction == null || prediction.unknown() ? 0.0
                : normalizeClass(prediction.predictedClass()) == faultClass ? prediction.confidence() : 0.0;
        double score = Math.min(0.97, ruleScore * 0.6 + mlScore * 0.4);
        if (prediction == null) {
            score = ruleScore;
        }
        return Math.round(score * 1000d) / 1000d;
    }

    private List<CandidateInternal> rootCandidates(List<Map<String, Object>> events, FaultClass faultClass,
            String requestedDevice) {
        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, List<String>> reasons = new LinkedHashMap<>();
        for (Map<String, Object> event : events) {
            String deviceId = String.valueOf(event.getOrDefault("deviceId", ""));
            if (deviceId.isBlank() || "null".equals(deviceId)) {
                continue;
            }
            String type = String.valueOf(event.getOrDefault("eventType", ""));
            String severity = String.valueOf(event.getOrDefault("severity", ""));
            double weight = switch (type) {
                case "LINK_DOWN" -> 1.0;
                case "UNREACHABLE" -> 1.2;
                case "DNS_RESOLUTION_FAILED" -> 1.1;
                case "OSPF_NEIGHBOR_DOWN", "BGP_NEIGHBOR_DOWN" -> 0.9;
                case "PACKET_LOSS_OBSERVED", "LATENCY_OBSERVED", "CONGESTION_OBSERVED" -> 0.7;
                default -> 0.15;
            };
            if ("CRITICAL".equals(severity)) {
                weight += 0.2;
            } else if ("ERROR".equals(severity)) {
                weight += 0.1;
            }
            scores.merge(deviceId, weight, Double::sum);
            reasons.computeIfAbsent(deviceId, k -> new ArrayList<>()).add(type);
        }
        if (requestedDevice != null && !requestedDevice.isBlank()) {
            scores.merge(requestedDevice, 0.8, Double::sum);
            reasons.computeIfAbsent(requestedDevice, k -> new ArrayList<>()).add("operator-selected scope");
        }
        if (scores.isEmpty() && requestedDevice != null && !requestedDevice.isBlank()) {
            scores.put(requestedDevice, 0.2);
        }
        double max = scores.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        List<CandidateInternal> result = new ArrayList<>();
        int rank = 0;
        for (var entry : scores.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(3).toList()) {
            rank++;
            double topologyWeight = Math.min(0.18, topology.deviceDegree(entry.getKey()) * 0.03);
            double serviceWeight = Math.min(0.12, topology.serviceCount(entry.getKey()) * 0.06);
            double score = Math.min(0.98, entry.getValue() / Math.max(1.0, max) * 0.70 + topologyWeight + serviceWeight);
            String name = topology.deviceName(entry.getKey()).orElse(entry.getKey());
            String reason = "Signals: " + String.join(", ", reasons.getOrDefault(entry.getKey(), List.of("scope")))
                    + ". Topology degree=" + topology.deviceDegree(entry.getKey())
                    + ", services hosted=" + topology.serviceCount(entry.getKey())
                    + ". Candidate ranking is a heuristic, not proven causality.";
            result.add(new CandidateInternal(entry.getKey(), name, Math.round(score * 1000d) / 1000d, reason, rank));
        }
        if (faultClass == FaultClass.HEALTHY) {
            return List.of();
        }
        return result;
    }

    private List<DiagnosisDtos.EvidenceView> evidence(List<Map<String, Object>> events, FaultClass faultClass,
            boolean supporting) {
        List<DiagnosisDtos.EvidenceView> result = new ArrayList<>();
        for (Map<String, Object> event : events.stream()
                .sorted(Comparator.comparing((Map<String, Object> e) -> severityRank(str(e.get("severity"))))
                        .reversed().thenComparing(e -> String.valueOf(e.get("observedAt")), Comparator.reverseOrder()))
                .limit(20).toList()) {
            String type = str(event.get("eventType"));
            FaultClass observed = classForEvent(type);
            boolean matches = observed == faultClass || (faultClass == FaultClass.UNKNOWN && !"HEALTHY".equals(observed.name()));
            boolean isContradiction = "LINK_UP".equals(type) || "OSPF_NEIGHBOR_UP".equals(type)
                    || "BGP_NEIGHBOR_UP".equals(type) || "HEALTHY".equals(type);
            if (supporting && matches) {
                result.add(evidenceView(event, true, 0.8));
            } else if (!supporting && isContradiction) {
                result.add(evidenceView(event, false, 0.6));
            }
            if (result.size() >= 8) {
                break;
            }
        }
        return result;
    }

    private DiagnosisDtos.EvidenceView evidenceView(Map<String, Object> event, boolean supports, double confidence) {
        return new DiagnosisDtos.EvidenceView(
                "ev-" + UUID.randomUUID(),
                str(event.get("eventId")),
                "NORMALIZED_OBSERVATION",
                str(event.get("eventType")) + ": " + str(event.get("message")),
                "CLICKHOUSE.normalized_events",
                event.get("observedAt") instanceof Instant i ? i : Instant.now(),
                supports,
                confidence,
                str(event.get("mode")),
                "OBSERVED_AT_" + str(event.get("observedAt")));
    }

    private Map<String, Double> features(List<Map<String, Object>> events, List<Map<String, Object>> metrics) {
        Map<String, Double> features = new LinkedHashMap<>();
        features.put("event_count", (double) events.size());
        features.put("error_count", events.stream().filter(e -> "ERROR".equals(e.get("severity"))
                || "CRITICAL".equals(e.get("severity"))).count() * 1.0);
        features.put("link_down_count", countType(events, "LINK_DOWN"));
        features.put("link_up_count", countType(events, "LINK_UP"));
        features.put("dns_failure_count", countType(events, "DNS_RESOLUTION_FAILED"));
        features.put("ospf_down_count", countType(events, "OSPF_NEIGHBOR_DOWN"));
        features.put("bgp_down_count", countType(events, "BGP_NEIGHBOR_DOWN"));
        features.put("unreachable_count", countType(events, "UNREACHABLE"));
        features.put("interface_flap_count", countType(events, "INTERFACE_FLAPPING"));
        features.put("packet_loss_pct", metric(metrics, "loss"));
        features.put("latency_ms", metric(metrics, "latency"));
        features.put("jitter_ms", metric(metrics, "jitter"));
        features.put("throughput_mbps", metric(metrics, "throughput"));
        features.put("utilization_pct", metric(metrics, "utilization"));
        // Feature names consumed by the Python model (apps/ml-service NUMERIC_FEATURES).
        features.put("link_down_count", countType(events, "LINK_DOWN"));
        features.put("neighbor_loss_count", countType(events, "OSPF_NEIGHBOR_DOWN") + countType(events, "BGP_NEIGHBOR_DOWN"));
        features.put("latency_ms_p95", metric(metrics, "latency"));
        features.put("queue_depth_pct", metric(metrics, "utilization"));
        features.put("dns_failure_rate", events.isEmpty() ? 0d
                : Math.min(1d, countType(events, "DNS_RESOLUTION_FAILED") / Math.max(1d, events.size())));
        features.put("timeout_count", countType(events, "UNREACHABLE"));
        boolean linkUp = events.stream().anyMatch(e -> "LINK_UP".equals(e.get("eventType")));
        features.put("availability_pct", events.isEmpty() ? 100d : (linkUp ? 100d : Math.max(0d, 100d - 20d * countType(events, "UNREACHABLE"))));
        return features;
    }

    private double metric(List<Map<String, Object>> metrics, String contains) {
        return metrics.stream().filter(m -> str(m.get("metric")).toLowerCase(Locale.ROOT).contains(contains))
                .mapToDouble(m -> m.get("maximum") instanceof Number n ? n.doubleValue() : 0d).max().orElse(0d);
    }

    private double countType(List<Map<String, Object>> events, String type) {
        return events.stream().filter(e -> type.equals(e.get("eventType"))).count() * 1.0;
    }

    private List<String> limitations(String mode, List<Map<String, Object>> events, List<Map<String, Object>> metrics,
            MlClient.MlPrediction prediction, String mlError, FaultClass faultClass) {
        List<String> limitations = new ArrayList<>();
        limitations.add("Fusion score is a heuristic ranking, not a calibrated probability. Correlation does not establish causality.");
        if ("SIMULATED".equals(mode) || "REPLAY".equals(mode) || "OFFLINE".equals(mode)) {
            limitations.add("Evidence mode is " + mode + ". This is not live Containerlab evidence.");
        }
        if (metrics.isEmpty()) {
            limitations.add("No numerical measurements were present for this window; multimodal claims are limited.");
        }
        if (prediction == null) {
            limitations.add("ML service unavailable or not called: " + (mlError == null ? "no evidence" : mlError)
                    + ". Result is rule-only and DEGRADED.");
        } else if (prediction.unknown()) {
            limitations.add("ML model returned UNKNOWN/insufficient evidence; the class was not forced.");
        }
        if (!SUPPORTED.contains(faultClass.name())) {
            limitations.add("Fault class " + faultClass.name() + " is not in the experimentally validated suite.");
        }
        limitations.add("Declared topology observed state is UNKNOWN unless live probe telemetry has been ingested.");
        return limitations;
    }

    private static FaultClass classForEvent(String type) {
        if (type == null || type.isBlank()) {
            return FaultClass.UNKNOWN;
        }
        String normalized = type.trim().toUpperCase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "LINK_DOWN", "LINK_FAILURE" -> FaultClass.LINK_FAILURE;
            case "UNREACHABLE", "ROUTER_UNAVAILABLE", "ROUTER_DOWN" -> FaultClass.ROUTER_UNAVAILABLE;
            case "DNS_RESOLUTION_FAILED", "DNS_FAILURE", "DNS" -> FaultClass.DNS_FAILURE;
            case "PACKET_LOSS_OBSERVED", "PACKET_LOSS", "LOSS" -> FaultClass.PACKET_LOSS;
            case "LATENCY_OBSERVED", "HIGH_LATENCY", "LATENCY" -> FaultClass.HIGH_LATENCY;
            case "CONGESTION_OBSERVED", "CONGESTION" -> FaultClass.CONGESTION;
            case "OSPF_NEIGHBOR_DOWN", "OSPF_ADJACENCY_FAILURE" -> FaultClass.OSPF_ADJACENCY_FAILURE;
            case "BGP_NEIGHBOR_DOWN", "BGP_SESSION_FAILURE" -> FaultClass.BGP_SESSION_FAILURE;
            case "INTERFACE_FLAPPING" -> FaultClass.INTERFACE_FLAPPING;
            case "HEALTHY" -> FaultClass.HEALTHY;
            default -> FaultClass.UNKNOWN;
        };
    }

    public static FaultClass normalizeClass(String value) {
        if (value == null) {
            return FaultClass.UNKNOWN;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        try {
            return FaultClass.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            return switch (normalized) {
                case "NORMAL", "NO_FAULT", "OK" -> FaultClass.HEALTHY;
                case "LINK_DOWN", "LINK_UNAVAILABLE" -> FaultClass.LINK_FAILURE;
                case "ROUTER_DOWN" -> FaultClass.ROUTER_UNAVAILABLE;
                case "LATENCY" -> FaultClass.HIGH_LATENCY;
                case "DNS" -> FaultClass.DNS_FAILURE;
                case "LOSS" -> FaultClass.PACKET_LOSS;
                default -> FaultClass.UNKNOWN;
            };
        }
    }

    private String modeOf(List<Map<String, Object>> events, List<Map<String, Object>> metrics) {
        Set<String> modes = new HashSet<>();
        for (Map<String, Object> event : events) {
            modes.add(str(event.get("mode")));
        }
        for (Map<String, Object> metric : metrics) {
            modes.add(str(metric.get("mode")));
        }
        if (modes.contains("LIVE")) {
            return modes.size() > 1 ? "DEGRADED" : "LIVE";
        }
        if (modes.contains("REPLAY")) {
            return "REPLAY";
        }
        if (modes.contains("SIMULATED")) {
            return "SIMULATED";
        }
        if (modes.contains("OFFLINE")) {
            return "OFFLINE";
        }
        return "UNAVAILABLE";
    }

    private List<String> distinctDevices(List<Map<String, Object>> events) {
        return events.stream().map(e -> str(e.get("deviceId"))).filter(s -> !s.isBlank()).distinct().limit(20).toList();
    }

    private String deviceLabel(String deviceId) {
        return topology.deviceName(deviceId).orElse(deviceId);
    }

    private String severityFor(FaultClass faultClass) {
        return switch (faultClass) {
            case ROUTER_UNAVAILABLE, MULTIPLE_FAULTS -> "CRITICAL";
            case LINK_FAILURE, DNS_FAILURE, CONGESTION -> "HIGH";
            case PACKET_LOSS, HIGH_LATENCY, OSPF_ADJACENCY_FAILURE, BGP_SESSION_FAILURE -> "MEDIUM";
            default -> "LOW";
        };
    }

    private static int severityRank(String severity) {
        return switch (severity == null ? "" : severity) {
            case "CRITICAL" -> 4;
            case "ERROR" -> 3;
            case "WARNING" -> 2;
            default -> 1;
        };
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private record CandidateInternal(String deviceId, String deviceName, double score, String rationale, int rank) {
    }
}
