package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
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
        @NotNull OperatingMode mode,
        @Pattern(regexp = "^[A-Za-z0-9._:-]{0,80}$") String experimentId) {

    private static final int MAX_ATTRIBUTE_DEPTH = 4;
    private static final int MAX_ATTRIBUTE_NODES = 128;
    private static final int MAX_ATTRIBUTE_TEXT_CHARS = 4096;
    private static final int MAX_ATTRIBUTE_KEY_CHARS = 128;

    /** Reject unbounded or non-JSON-compatible attribute trees before persistence. */
    public void validateAttributes() {
        for (int eventIndex = 0; eventIndex < events.size(); eventIndex++) {
            Map<String, Object> attributes = events.get(eventIndex).attributes();
            if (attributes == null) {
                continue;
            }
            int[] counts = new int[2]; // visited nodes, cumulative text characters
            Deque<AttributeValue> pending = new ArrayDeque<>();
            pending.push(new AttributeValue(attributes, 1));
            while (!pending.isEmpty()) {
                AttributeValue current = pending.pop();
                counts[0]++;
                if (counts[0] > MAX_ATTRIBUTE_NODES) {
                    throw invalidAttributes(eventIndex, "contain more than 128 values");
                }
                if (current.depth() > MAX_ATTRIBUTE_DEPTH) {
                    throw invalidAttributes(eventIndex, "be nested more than 4 levels");
                }
                Object value = current.value();
                if (value instanceof Map<?, ?> map) {
                    if (counts[0] + pending.size() + map.size() > MAX_ATTRIBUTE_NODES) {
                        throw invalidAttributes(eventIndex, "contain more than 128 values");
                    }
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (!(entry.getKey() instanceof String key) || key.length() > MAX_ATTRIBUTE_KEY_CHARS) {
                            throw invalidAttributes(eventIndex, "use string keys up to 128 characters");
                        }
                        counts[1] += key.length();
                        pending.push(new AttributeValue(entry.getValue(), current.depth() + 1));
                    }
                } else if (value instanceof List<?> list) {
                    if (counts[0] + pending.size() + list.size() > MAX_ATTRIBUTE_NODES) {
                        throw invalidAttributes(eventIndex, "contain more than 128 values");
                    }
                    for (Object child : list) {
                        pending.push(new AttributeValue(child, current.depth() + 1));
                    }
                } else if (value instanceof String text) {
                    counts[1] += text.length();
                } else if (value instanceof Number number) {
                    if (!Double.isFinite(number.doubleValue())) {
                        throw invalidAttributes(eventIndex, "contain only finite numbers");
                    }
                } else if (value != null && !(value instanceof Boolean)) {
                    throw invalidAttributes(eventIndex, "contain only JSON-compatible values");
                }
                if (counts[1] > MAX_ATTRIBUTE_TEXT_CHARS) {
                    throw invalidAttributes(eventIndex, "contain more than 4096 text characters");
                }
            }
        }
    }

    private static IllegalArgumentException invalidAttributes(int eventIndex, String reason) {
        return new IllegalArgumentException("Event " + eventIndex + " attributes must " + reason + ".");
    }

    private record AttributeValue(Object value, int depth) {
    }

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
            @Size(max = 128) String correlationId,
            Map<String, Object> attributes,
            @Size(max = 40) String facility,
            @Min(0) @Max(100) Integer priority) {
    }
}
