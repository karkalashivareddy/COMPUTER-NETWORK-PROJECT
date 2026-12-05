package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record IngestionRequest(
        @NotNull @Size(min = 1, max = 500) List<@Valid EventInput> events,
        @Pattern(regexp = "^[A-Za-z0-9._:-]{0,80}$") String provenance,
        OperatingMode mode,
        @Pattern(regexp = "^[A-Za-z0-9._:-]{0,80}$") String experimentId) {

    public record EventInput(
            @Pattern(regexp = "^[A-Za-z0-9._:-]{0,120}$") String eventId,
            @NotBlank @Size(max = 120) String sourceId,
            @Size(max = 120) String deviceId,
            @Size(max = 160) String interfaceId,
            @Size(max = 8192) String rawMessage,
            Instant observedAt,
            EventCategory category,
            @Size(max = 40) String protocol,
            Severity severity,
            @Size(max = 80) String eventType,
            @Size(max = 4096) String message,
            String correlationId,
            Map<String, Object> attributes,
            @Size(max = 40) String facility,
            @Min(0) @Max(100) Integer priority) {
    }
}
