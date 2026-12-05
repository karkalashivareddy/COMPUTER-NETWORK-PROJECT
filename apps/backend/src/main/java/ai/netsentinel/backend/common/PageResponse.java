package ai.netsentinel.backend.common;

import java.time.Instant;
import java.util.List;

public record PageResponse<T>(List<T> items, long total, int page, int size, Instant generatedAt) {

    public PageResponse {
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> of(List<T> items, long total, int page, int size) {
        return new PageResponse<>(items, total, page, size, Instant.now());
    }
}
