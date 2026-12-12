package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.Map;

import ai.netsentinel.backend.domain.OperatingMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class TelemetryDtos {

    private static final double MAX_ABS_MEASUREMENT_VALUE = 1.0e12;

    private TelemetryDtos() {
    }

    public record ProbeRequest(
            @NotBlank @Size(max = 40) String probeType,
            @NotBlank @Size(max = 120) String sourceId,
            @NotBlank @Size(max = 255) String target,
            @Size(max = 120) String deviceId,
            @Size(max = 160) String interfaceId,
            Instant observedAt,
            boolean success,
            @Min(0) @Max(600000) double latencyMs,
            @Min(0) @Max(100) double lossPct,
            @Min(0) @Max(600000) double jitterMs,
            @Size(max = 2048) String detail,
            @Size(max = 80) String experimentId,
            @Size(max = 40) String provenance,
            @NotNull OperatingMode mode) {
    }

    public record MeasurementRequest(
            @NotBlank @Size(max = 120) String deviceId,
            @Size(max = 160) String interfaceId,
            @NotBlank @Size(max = 80) String metric,
            @NotNull Double value,
            @NotBlank @Size(max = 20) String unit,
            Instant observedAt,
            @Size(max = 80) String experimentId,
            @Size(max = 40) String provenance,
            @NotNull OperatingMode mode) {

        public MeasurementRequest {
            if (value != null && (!Double.isFinite(value) || Math.abs(value) > MAX_ABS_MEASUREMENT_VALUE)) {
                throw new IllegalArgumentException("Measurement value must be finite and within +/-1e12.");
            }
        }
    }

    public record IngestResult(int accepted, int duplicates, String experimentId, String mode, Instant ingestedAt,
            String note) {
    }

    public record ProbeResult(String observationId, String mode, Instant observedAt, String note) {
    }

    public record MeasurementResult(String measurementId, String mode, Instant observedAt, String note) {
    }

    public record TelemetrySummary(Map<String, Object> summary, String source, Instant generatedAt) {
    }
}
