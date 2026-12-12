package ai.netsentinel.backend.incident;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.common.Exceptions.NotFoundException;
import ai.netsentinel.backend.domain.FaultClass;
import ai.netsentinel.backend.domain.IncidentStatus;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    private final IncidentRepository incidents;
    private final TelemetryRepository telemetry;
    private final AuditService audit;
    private final EventStreamService stream;

    public IncidentService(IncidentRepository incidents, TelemetryRepository telemetry, AuditService audit,
            EventStreamService stream) {
        this.incidents = incidents;
        this.telemetry = telemetry;
        this.audit = audit;
        this.stream = stream;
    }

    public List<Map<String, Object>> list(String status, String severity, String search, int page, int size) {
        return incidents.list(normalize(status), normalize(severity), search, Math.max(0, page),
                Math.min(100, Math.max(1, size)));
    }

    public long count(String status, String severity, String search) {
        return incidents.count(normalize(status), normalize(severity), search);
    }

    public IncidentDtos.IncidentDetail detail(String id) {
        Map<String, Object> found = incidents.find(id)
                .orElseThrow(() -> new NotFoundException("Incident " + id + " does not exist."));
        @SuppressWarnings("unchecked")
        Map<String, Object> diagnosis = found.get("diagnosis") instanceof Map<?, ?> map
                ? (Map<String, Object>) map
                : Map.of();
        List<String> warnings = new ArrayList<>();
        List<Map<String, Object>> timeline;
        try {
            timeline = telemetry.incidentTimeline(id);
        } catch (RuntimeException ex) {
            timeline = List.of();
            warnings.add("ClickHouse timeline unavailable: " + ex.getMessage());
        }
        if (diagnosis.isEmpty()) {
            warnings.add("No stored diagnosis is attached. Run a diagnosis to populate explainable evidence.");
        }
        return new IncidentDtos.IncidentDetail(found, diagnosis, incidents.evidence(id), incidents.notes(id),
                incidents.recoveries(id), timeline, warnings);
    }

    public IncidentDtos.IncidentStats stats() {
        Map<String, Object> row = incidents.stats();
        return new IncidentDtos.IncidentStats(number(row, "total"), number(row, "open"), number(row, "resolved"),
                number(row, "critical"), number(row, "high"), Instant.now(), "NEO4J.Incident");
    }

    public Map<String, Object> create(IncidentDtos.CreateIncidentRequest request) {
        FaultClass faultClass = parseFaultClass(request.faultClass());
        String severity = normalizeSeverity(request.severity());
        String summary = request.summary() == null ? "" : request.summary();
        summary = "Operator-reported incident; not verified by live telemetry. " + summary;
        String incidentId = incidents.create(request.title(), summary, IncidentStatus.DETECTED.name(), severity,
                "OFFLINE", faultClass.name(), 0d, "OPERATOR_REPORT", AuditService.currentActor(),
                request.deviceId() == null || request.deviceId().isBlank() ? List.of() : List.of(request.deviceId()));
        audit.record("INCIDENT_CREATED", "Incident", incidentId, "SUCCESS",
                Map.of("source", "OPERATOR_REPORT", "severity", severity, "faultClass", faultClass.name()));
        stream.publish("incident.created", Map.of("incidentId", incidentId, "severity", severity,
                "faultClass", faultClass.name(), "mode", "OFFLINE", "source", "OPERATOR_REPORT"));
        return incidents.find(incidentId).orElseThrow(() -> new NotFoundException("Created incident could not be read."));
    }

    public Map<String, Object> transition(String incidentId, IncidentDtos.TransitionRequest request) {
        Map<String, Object> current = incidents.find(incidentId)
                .orElseThrow(() -> new NotFoundException("Incident " + incidentId + " does not exist."));
        String currentStatus = String.valueOf(current.get("status"));
        IncidentStatus from = parseStatus(currentStatus, "Current status is not a known incident state.");
        IncidentStatus to = parseStatus(request.nextStatus(), "Requested status is not a known incident state.");
        if (!from.canTransitionTo(to)) {
            throw new ConflictException("Illegal incident transition " + from + " -> " + to + ".");
        }
        if ((to == IncidentStatus.VERIFIED || to == IncidentStatus.RESOLVED)
                && !incidents.hasSuccessfulRecoveryVerification(incidentId)) {
            throw new ConflictException("Incident verification or resolution requires a successful independent "
                    + "recovery verification attached to an executed action.");
        }
        String timestampField = switch (to) {
            case ACKNOWLEDGED -> "acknowledgedAt";
            case MITIGATED -> "mitigatedAt";
            case VERIFIED -> "verifiedAt";
            case RESOLVED -> "resolvedAt";
            default -> "";
        };
        int newVersion = incidents.updateStatus(incidentId, request.expectedVersion(), to.name(),
                AuditService.currentActor(), request.note(), timestampField);
        if (newVersion == 0) {
            throw new ConflictException("Incident was modified concurrently (expected version "
                    + request.expectedVersion() + "). Refresh and retry.");
        }
        audit.record("INCIDENT_STATUS_CHANGED", "Incident", incidentId, "SUCCESS",
                Map.of("from", from.name(), "to", to.name(), "version", newVersion));
        stream.publish("incident.updated", Map.of("incidentId", incidentId, "from", from.name(),
                "to", to.name(), "version", newVersion));
        try {
            telemetry.insertIncidentTimeline(UUID.randomUUID().toString(), incidentId, null, Instant.now(),
                    "STATUS_CHANGE", from + " -> " + to + (request.note() == null ? "" : ": " + request.note()),
                    String.valueOf(current.getOrDefault("mode", "OFFLINE")));
        } catch (RuntimeException ex) {
            log.warn("Could not persist incident timeline status change: {}", ex.getMessage());
        }
        return incidents.find(incidentId).orElseThrow(() -> new NotFoundException("Incident disappeared after update."));
    }

    public Map<String, Object> addNote(String incidentId, String body) {
        if (incidents.find(incidentId).isEmpty()) {
            throw new NotFoundException("Incident " + incidentId + " does not exist.");
        }
        String noteId = "note-" + UUID.randomUUID();
        incidents.addNote(incidentId, noteId, AuditService.currentActor(), body);
        audit.record("INCIDENT_NOTE_ADDED", "Incident", incidentId, "SUCCESS", Map.of("noteId", noteId));
        return Map.of("id", noteId, "incidentId", incidentId, "author", AuditService.currentActor(),
                "body", body, "createdAt", Instant.now());
    }

    private static long number(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeSeverity(String value) {
        String normalized = normalize(value);
        return switch (normalized) {
            case "CRITICAL", "HIGH", "MEDIUM", "LOW" -> normalized;
            case "" -> "MEDIUM";
            default -> throw new IllegalArgumentException("Severity must be one of CRITICAL, HIGH, MEDIUM, LOW.");
        };
    }

    private static FaultClass parseFaultClass(String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            return FaultClass.UNKNOWN;
        }
        try {
            return FaultClass.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown fault class: " + value);
        }
    }

    private static IncidentStatus parseStatus(String value, String message) {
        try {
            return IncidentStatus.valueOf(normalize(value));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(message);
        }
    }
}
