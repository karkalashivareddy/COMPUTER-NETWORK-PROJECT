package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.Map;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;

public record NormalizedEvent(
        String eventId,
        String sourceId,
        String deviceId,
        String interfaceId,
        Instant observedAt,
        Instant ingestedAt,
        EventCategory category,
        String protocol,
        Severity severity,
        String eventType,
        String message,
        String templateId,
        Map<String, Object> attributes,
        int schemaVersion,
        String correlationId,
        String experimentId,
        String provenance,
        OperatingMode mode,
        String rawRef,
        String rawMessage,
        String facility,
        boolean redactionApplied) {
}
