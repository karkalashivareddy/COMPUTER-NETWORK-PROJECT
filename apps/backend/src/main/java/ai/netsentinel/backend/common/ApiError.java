package ai.netsentinel.backend.common;

import java.time.Instant;
import java.util.Map;

public record ApiError(
        String code,
        String message,
        String correlationId,
        Instant timestamp,
        Map<String, String> details) {

    public static ApiError of(String code, String message, String correlationId, Map<String, String> details) {
        return new ApiError(code, message, correlationId, Instant.now(), details == null ? Map.of() : details);
    }
}
