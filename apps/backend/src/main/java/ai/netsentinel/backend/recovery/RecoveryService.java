package ai.netsentinel.backend.recovery;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.common.Exceptions.ForbiddenOperationException;
import ai.netsentinel.backend.common.Exceptions.LabUnavailableException;
import ai.netsentinel.backend.common.Exceptions.NotFoundException;
import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.incident.IncidentDtos;
import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

/**
 * Bounded recovery orchestration. Actions are allowlisted, scoped to one device
 * and never accept free-form commands. Execution requires both an explicit
 * approval and a configured live lab control adapter; without one the action is
 * refused rather than marked successful.
 */
@Service
public class RecoveryService {

    private static final Logger log = LoggerFactory.getLogger(RecoveryService.class);
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._:/-]{0,119}$");

    private static final Map<String, ActionSpec> ACTIONS = Map.of(
            "INTERFACE_RESTORE", new ActionSpec("INTERFACE_RESTORE",
                    "No shutdown of one interface and restore its prior configuration.", Set.of("interfaceName")),
            "CONFIG_ROLLBACK", new ActionSpec("CONFIG_ROLLBACK",
                    "Roll a device back to a previously captured configuration snapshot.", Set.of("configurationId")),
            "BGP_SESSION_RESET", new ActionSpec("BGP_SESSION_RESET",
                    "Clear one BGP neighbor session so it re-establishes.", Set.of()),
            "OSPF_PROCESS_RESTART", new ActionSpec("OSPF_PROCESS_RESTART",
                    "Restart the OSPF process on one device.", Set.of()),
            "SERVICE_RESTART", new ActionSpec("SERVICE_RESTART",
                    "Restart a declared lab service container.", Set.of("serviceId")));

    private final IncidentRepository incidents;
    private final TelemetryRepository telemetry;
    private final AuditService audit;
    private final EventStreamService stream;
    private final AppProperties properties;

    public RecoveryService(IncidentRepository incidents, TelemetryRepository telemetry, AuditService audit,
            EventStreamService stream, AppProperties properties) {
        this.incidents = incidents;
        this.telemetry = telemetry;
        this.audit = audit;
        this.stream = stream;
        this.properties = properties;
    }

    public List<String> allowedActions() {
        return ACTIONS.keySet().stream().sorted().toList();
    }

    public Map<String, Object> propose(String incidentId, IncidentDtos.RecoveryRequest request) {
        if (incidents.find(incidentId).isEmpty()) {
            throw new NotFoundException("Incident " + incidentId + " does not exist.");
        }
        String actionType = normalize(request.actionType());
        ActionSpec spec = ACTIONS.get(actionType);
        if (spec == null) {
            throw new IllegalArgumentException("Recovery action is not allowlisted. Allowed: " + allowedActions());
        }
        Map<String, Object> parameters = validateParameters(actionType, request.parameters());
        if (request.rationale() == null || request.rationale().isBlank()) {
            throw new IllegalArgumentException("A rationale is required for every recovery action.");
        }
        String id = incidents.createRecovery(incidentId, actionType, request.targetDeviceId(), parameters,
                request.rationale(), AuditService.currentActor());
        audit.record("RECOVERY_PROPOSED", "RecoveryAction", id, "SUCCESS",
                Map.of("incidentId", incidentId, "actionType", actionType));
        stream.publish("recovery.proposed", Map.of("recoveryId", id, "incidentId", incidentId,
                "actionType", actionType, "status", "PROPOSED"));
        return view(id);
    }

    public Map<String, Object> approve(String recoveryId, String note) {
        Map<String, Object> action = incidents.recovery(recoveryId)
                .orElseThrow(() -> new NotFoundException("Recovery action " + recoveryId + " does not exist."));
        if (!"PROPOSED".equals(action.get("status"))) {
            throw new ConflictException("Only PROPOSED actions can be approved. Current status: " + action.get("status"));
        }
        if (!incidents.updateRecoveryStatus(recoveryId, "PROPOSED", "APPROVED", AuditService.currentActor(), "")) {
            throw new ConflictException("Approval failed due to a concurrent state change.");
        }
        audit.record("RECOVERY_APPROVED", "RecoveryAction", recoveryId, "SUCCESS",
                Map.of("note", note == null ? "" : note));
        stream.publish("recovery.approved", Map.of("recoveryId", recoveryId, "status", "APPROVED"));
        return view(recoveryId);
    }

    public Map<String, Object> reject(String recoveryId, String note) {
        Map<String, Object> action = incidents.recovery(recoveryId)
                .orElseThrow(() -> new NotFoundException("Recovery action " + recoveryId + " does not exist."));
        if (!"PROPOSED".equals(action.get("status")) && !"APPROVED".equals(action.get("status"))) {
            throw new ConflictException("Only PROPOSED or APPROVED actions can be rejected.");
        }
        incidents.updateRecoveryStatus(recoveryId, String.valueOf(action.get("status")), "REJECTED",
                AuditService.currentActor(), note == null ? "" : note);
        audit.record("RECOVERY_REJECTED", "RecoveryAction", recoveryId, "SUCCESS",
                Map.of("note", note == null ? "" : note));
        return view(recoveryId);
    }

    public Map<String, Object> execute(String recoveryId) {
        Map<String, Object> action = incidents.recovery(recoveryId)
                .orElseThrow(() -> new NotFoundException("Recovery action " + recoveryId + " does not exist."));
        if (!"APPROVED".equals(action.get("status"))) {
            throw new ConflictException("Only APPROVED actions can be executed. Current status: " + action.get("status"));
        }
        if (!properties.labControlEnabled()) {
            audit.record("RECOVERY_EXECUTION_REFUSED", "RecoveryAction", recoveryId, "BLOCKED",
                    Map.of("reason", "lab control disabled"));
            throw new LabUnavailableException("Live lab control is disabled. Recovery was not executed and no success is claimed.");
        }
        // There is no live control adapter in this build. Refuse rather than fabricate execution.
        incidents.updateRecoveryStatus(recoveryId, "APPROVED", "FAILED", AuditService.currentActor(),
                "No live lab control adapter is configured; execution was not attempted.");
        audit.record("RECOVERY_EXECUTION_REFUSED", "RecoveryAction", recoveryId, "FAILED",
                Map.of("reason", "no live lab control adapter"));
        throw new LabUnavailableException(
                "Live lab control adapter is not configured. The action was marked FAILED and must be retried after a real adapter is installed.");
    }

    public Map<String, Object> verify(String recoveryId, IncidentDtos.VerifyRequest request) {
        Map<String, Object> action = incidents.recovery(recoveryId)
                .orElseThrow(() -> new NotFoundException("Recovery action " + recoveryId + " does not exist."));
        if (!"EXECUTED".equals(action.get("status"))) {
            throw new ConflictException(
                    "Independent verification requires an EXECUTED action. Current status: " + action.get("status")
                            + ". Verification is never inferred from intent.");
        }
        String deviceId = String.valueOf(action.getOrDefault("targetDeviceId", ""));
        String target = request != null && request.target() != null && !request.target().isBlank()
                ? request.target()
                : deviceId;
        String incidentId = String.valueOf(action.getOrDefault("incidentId", ""));
        List<Map<String, Object>> probes;
        try {
            probes = telemetry.latestProbes(target, 20);
        } catch (RuntimeException ex) {
            probes = List.of();
            log.warn("Probe verification unavailable: {}", ex.getMessage());
        }
        boolean success = probes.stream().anyMatch(p -> Boolean.TRUE.equals(p.get("success")));
        String detail = probes.isEmpty()
                ? "No independent probe observations were found for target '" + target
                        + "'. Verification cannot claim recovery."
                : "Evaluated " + probes.size() + " probe observations; success=" + success
                        + ". Only probe evidence stored in ClickHouse is used.";
        incidents.addVerification(recoveryId, incidentId, "INDEPENDENT_PROBE", target, success, detail,
                probes.isEmpty() ? "UNAVAILABLE" : "OBSERVED");
        audit.record("RECOVERY_VERIFIED", "RecoveryAction", recoveryId, success ? "PASS" : "FAIL",
                Map.of("target", target, "probeCount", probes.size()));
        stream.publish("recovery.verified", Map.of("recoveryId", recoveryId, "success", success,
                "probeCount", probes.size()));
        return view(recoveryId);
    }

    public Map<String, Object> view(String recoveryId) {
        Map<String, Object> action = incidents.recovery(recoveryId)
                .orElseThrow(() -> new NotFoundException("Recovery action " + recoveryId + " does not exist."));
        return Map.of("action", action, "verifications", incidents.verifications(recoveryId),
                "allowedActions", allowedActions(),
                "executionSemantics",
                "Allowlisted, single-device actions. Execution requires approval and a configured live lab adapter; "
                        + "verification requires independent ClickHouse probe evidence.");
    }

    public List<Map<String, Object>> timeline(int limit) {
        return incidents.allRecoveries(limit);
    }

    private Map<String, Object> validateParameters(String actionType, Map<String, Object> supplied) {
        ActionSpec spec = ACTIONS.get(actionType);
        Map<String, Object> clean = new LinkedHashMap<>();
        Map<String, Object> input = supplied == null ? Map.of() : supplied;
        for (String key : input.keySet()) {
            if (!spec.allowedParameters().contains(key)) {
                throw new IllegalArgumentException("Parameter '" + key + "' is not allowed for " + actionType
                        + ". Allowed parameters: " + spec.allowedParameters());
            }
        }
        for (String required : spec.allowedParameters()) {
            Object value = input.get(required);
            String text = value == null ? "" : String.valueOf(value).trim();
            if (text.isEmpty()) {
                throw new IllegalArgumentException("Parameter '" + required + "' is required for " + actionType + ".");
            }
            if (!SAFE_IDENTIFIER.matcher(text).matches()) {
                throw new IllegalArgumentException("Parameter '" + required + "' contains unsupported characters.");
            }
            clean.put(required, text);
        }
        return clean;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private record ActionSpec(String name, String description, Set<String> allowedParameters) {
    }
}
