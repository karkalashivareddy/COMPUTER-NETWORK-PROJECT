package ai.netsentinel.backend.report;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.incident.IncidentService;
import ai.netsentinel.backend.ml.MlClient;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final IncidentService incidents;
    private final IncidentRepository incidentRepository;
    private final TelemetryRepository telemetry;
    private final MlClient ml;

    public ReportService(IncidentService incidents, IncidentRepository incidentRepository,
            TelemetryRepository telemetry, MlClient ml) {
        this.incidents = incidents;
        this.incidentRepository = incidentRepository;
        this.telemetry = telemetry;
        this.ml = ml;
    }

    public Map<String, Object> incidentReport(String incidentId) {
        var detail = incidents.detail(incidentId);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("reportType", "INCIDENT_POST_INCIDENT");
        report.put("generatedAt", Instant.now());
        report.put("incident", detail.incident());
        report.put("diagnosis", detail.diagnosis());
        report.put("evidence", detail.evidence());
        report.put("timeline", detail.timeline());
        report.put("recoveries", detail.recoveries());
        report.put("notes", detail.notes());
        report.put("evidenceCount", detail.evidence().size());
        report.put("contradictingEvidenceCount",
                detail.evidence().stream().filter(e -> Boolean.FALSE.equals(e.get("supports"))).count());
        report.put("warnings", detail.warnings());
        report.put("limitations", List.of(
                "Diagnosis scores are heuristic fusion scores, not calibrated probabilities.",
                "Correlation in stored telemetry does not by itself prove causality.",
                "Operating mode is stated per record; DECLARED topology is not observed state."));
        return report;
    }

    public Map<String, Object> overview() {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("reportType", "SYSTEM_OVERVIEW");
        report.put("generatedAt", Instant.now());
        report.put("incidentStats", incidentRepository.stats());
        report.put("recentIncidents", incidentRepository.list("", "", "", 0, 10));
        try {
            report.put("telemetrySummary", telemetry.summary(60));
            report.put("recentPredictions", telemetry.recentPredictions(10));
            report.put("experiments", telemetry.experiments());
        } catch (RuntimeException ex) {
            report.put("telemetrySummary", Map.of("status", "UNAVAILABLE", "error", ex.getMessage()));
            report.put("recentPredictions", List.of());
            report.put("experiments", List.of());
            log.warn("Overview report telemetry unavailable: {}", ex.getMessage());
        }
        report.put("model", modelStatus());
        return report;
    }

    public Map<String, Object> experiments() {
        try {
            return Map.of("generatedAt", Instant.now(), "source", "CLICKHOUSE.normalized_events",
                    "experiments", telemetry.experiments(),
                    "semantics", "Experiment modes are stored provenance. LIVE means live lab ingestion; "
                            + "SIMULATED/OFFLINE/REPLAY are never presented as live evidence.");
        } catch (RuntimeException ex) {
            return Map.of("generatedAt", Instant.now(), "source", "CLICKHOUSE.normalized_events",
                    "status", "UNAVAILABLE", "error", String.valueOf(ex.getMessage()), "experiments", List.of());
        }
    }

    public Map<String, Object> modelStatus() {
        try {
            return Map.of("status", "AVAILABLE", "service", "netsentinel-ml-service",
                    "models", ml.models(), "semantics",
                    "Model cards and metrics are returned by the ML service. SIMULATED_OFFLINE training data is not production evidence.");
        } catch (RuntimeException ex) {
            return Map.of("status", "UNAVAILABLE", "service", "netsentinel-ml-service",
                    "error", String.valueOf(ex.getMessage()),
                    "semantics", "No model metadata is fabricated when the ML service is unavailable.");
        }
    }
}
