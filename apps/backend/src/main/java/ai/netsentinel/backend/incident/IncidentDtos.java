package ai.netsentinel.backend.incident;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    public record CreateIncidentRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String summary,
            @Size(max = 20) String severity,
            @Size(max = 60) String faultClass,
            @Size(max = 60) String deviceId) {
    }

    public record TransitionRequest(
            @Min(1) int expectedVersion,
            @NotBlank String nextStatus,
            @Size(max = 2000) String note) {
    }

    public record NoteRequest(@NotBlank @Size(max = 4000) String body) {
    }

    public record IncidentDetail(Map<String, Object> incident,
            Map<String, Object> diagnosis,
            List<Map<String, Object>> evidence,
            List<Map<String, Object>> notes,
            List<Map<String, Object>> recoveries,
            List<Map<String, Object>> timeline,
            List<String> warnings) {
    }

    public record IncidentStats(long total, long open, long resolved, long critical, long high,
            Instant generatedAt, String source) {
    }

    public record RecoveryRequest(
            @NotBlank @Size(max = 60) String actionType,
            @Size(max = 120) String targetDeviceId,
            Map<String, Object> parameters,
            @Size(max = 1000) String rationale) {
    }

    public record RecoveryDecisionRequest(@Size(max = 1000) String note) {
    }

    public record RecoveryView(Map<String, Object> action, List<Map<String, Object>> verifications,
            List<String> allowedActions, String executionSemantics) {
    }

    public record VerifyRequest(@Size(max = 200) String target,
            @Min(1) @Max(50) Integer attempts) {
    }

    public record DiagnosisRequestView(String diagnosisId, String incidentId, String mode) {
    }
}
