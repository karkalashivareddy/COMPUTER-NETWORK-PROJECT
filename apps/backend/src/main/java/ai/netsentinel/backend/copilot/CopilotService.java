package ai.netsentinel.backend.copilot;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.incident.IncidentService;
import ai.netsentinel.backend.report.ReportService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

/**
 * Retrieval-grounded operations assistant. This build has no generative model
 * wired in, so answers are deterministic summaries of stored records. The mode
 * and citations make that explicit; nothing is invented when data is missing.
 */
@Service
public class CopilotService {

    private final IncidentService incidents;
    private final IncidentRepository incidentRepository;
    private final TelemetryRepository telemetry;
    private final ReportService reports;

    public CopilotService(IncidentService incidents, IncidentRepository incidentRepository,
            TelemetryRepository telemetry, ReportService reports) {
        this.incidents = incidents;
        this.incidentRepository = incidentRepository;
        this.telemetry = telemetry;
        this.reports = reports;
    }

    public Map<String, Object> ask(String question, String incidentId) {
        String clean = sanitize(question);
        List<String> bullets = new ArrayList<>();
        List<String> citations = new ArrayList<>();
        List<String> limitations = new ArrayList<>();
        limitations.add("This assistant is deterministic retrieval, not a generative LLM. It only restates stored values.");
        limitations.add("Correlation does not establish causality; diagnosis scores are heuristic.");

        if (incidentId != null && !incidentId.isBlank()) {
            var detail = incidents.detail(incidentId);
            Map<String, Object> incident = detail.incident();
            citations.add("NEO4J:Incident:" + incidentId);
            bullets.add("Incident " + incident.get("id") + " — " + incident.get("title") + ".");
            bullets.add("Status=" + incident.get("status") + ", severity=" + incident.get("severity")
                    + ", mode=" + incident.get("mode") + ", faultClass=" + incident.get("faultClass") + ".");
            Map<String, Object> diagnosis = detail.diagnosis();
            if (diagnosis != null && !diagnosis.isEmpty()) {
                citations.add("NEO4J:Diagnosis:" + diagnosis.get("id"));
                bullets.add("Diagnosis " + diagnosis.get("predictedClass") + " with confidence "
                        + diagnosis.get("confidence") + " (" + diagnosis.get("confidenceSemantics") + ").");
                bullets.add("Explanation: " + diagnosis.get("explanation"));
            } else {
                bullets.add("No stored diagnosis is attached to this incident.");
            }
            long supporting = detail.evidence().stream().filter(e -> Boolean.TRUE.equals(e.get("supports"))).count();
            long contradicting = detail.evidence().size() - supporting;
            citations.add("NEO4J:EvidenceReference");
            bullets.add("Evidence: " + supporting + " supporting and " + contradicting + " contradicting item(s).");
            if (!detail.recoveries().isEmpty()) {
                citations.add("NEO4J:RecoveryAction");
                bullets.add("Recovery actions recorded: " + detail.recoveries().size()
                        + ". Execution and verification states are returned verbatim by the recovery API.");
            }
            bullets.addAll(detail.warnings());
            return response(clean, bullets, citations, limitations);
        }

        String lower = clean.toLowerCase(Locale.ROOT);
        try {
            Map<String, Object> stats = incidentRepository.stats();
            citations.add("NEO4J:Incident");
            bullets.add("Incidents: total=" + stats.getOrDefault("total", 0)
                    + ", open=" + stats.getOrDefault("open", 0)
                    + ", resolved=" + stats.getOrDefault("resolved", 0)
                    + ", critical=" + stats.getOrDefault("critical", 0) + ".");
            if (lower.contains("incident") || lower.contains("what") || lower.contains("status")) {
                List<Map<String, Object>> recent = incidentRepository.list("", "", "", 0, 5);
                for (Map<String, Object> incident : recent) {
                    bullets.add("Open item: " + incident.get("id") + " — " + incident.get("title")
                            + " (" + incident.get("status") + "/" + incident.get("severity") + ").");
                }
                if (recent.isEmpty()) {
                    bullets.add("No incidents are stored yet.");
                }
            }
        } catch (RuntimeException ex) {
            bullets.add("Incident store is unavailable: " + ex.getMessage());
        }

        try {
            Map<String, Object> summary = telemetry.summary(60);
            citations.add("CLICKHOUSE:normalized_events");
            bullets.add("Telemetry (60 min): events=" + summary.getOrDefault("total", 0)
                    + ", errors=" + summary.getOrDefault("errors", 0)
                    + ", affectedDevices=" + summary.getOrDefault("affectedDevices", 0)
                    + ", modes=" + summary.getOrDefault("modes", List.of()) + ".");
        } catch (RuntimeException ex) {
            bullets.add("Telemetry is unavailable: " + ex.getMessage());
        }

        Map<String, Object> model = reports.modelStatus();
        citations.add("ML_SERVICE:/api/v1/models");
        bullets.add("ML model status=" + model.get("status") + ".");

        return response(clean, bullets, citations, limitations);
    }

    private Map<String, Object> response(String question, List<String> bullets, List<String> citations,
            List<String> limitations) {
        String answer = bullets.isEmpty()
                ? "No stored records matched the question. Nothing was generated."
                : String.join(" ", bullets);
        return Map.of(
                "mode", "DETERMINISTIC_GROUNDED_ASSISTANT",
                "question", question,
                "answer", answer,
                "bullets", bullets,
                "citations", citations.stream().distinct().toList(),
                "limitations", limitations,
                "generatedAt", Instant.now(),
                "grounded", !bullets.isEmpty());
    }

    private static String sanitize(String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("A question is required.");
        }
        String cleaned = question.replaceAll("\\s+", " ").trim();
        return cleaned.length() > 500 ? cleaned.substring(0, 500) : cleaned;
    }
}
