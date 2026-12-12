package ai.netsentinel.backend.recovery;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.common.Exceptions.LabUnavailableException;
import ai.netsentinel.backend.common.Exceptions.NotFoundException;
import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.incident.IncidentDtos;
import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

/**
 * Bounded recovery orchestration. Actions are allowlisted, scoped to one device
 * and never accept free-form commands. No action is currently exposed because
 * this build has no scoped lab control adapter to execute and independently verify one.
 */
@Service
public class RecoveryService {

    private static final Logger log = LoggerFactory.getLogger(RecoveryService.class);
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
        return List.of();
    }

    public Map<String, Object> propose(String incidentId, IncidentDtos.RecoveryRequest request) {
        throw new IllegalArgumentException("Recovery action '" + request.actionType()
                + "' is not supported by the configured lab capabilities. No executable actions are registered.");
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
        if (allowedActions().isEmpty()) {
            throw new LabUnavailableException(
                    "No recovery action has a configured scoped adapter and scenario-specific verifier. "
                            + "Existing execution records cannot be verified from generic probe history.");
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
                "No executable actions are registered until a scoped lab adapter and independent verification are configured; "
                        + "the execution endpoint remains fail-closed.");
    }

    public List<Map<String, Object>> timeline(int limit) {
        return incidents.allRecoveries(limit);
    }

}
