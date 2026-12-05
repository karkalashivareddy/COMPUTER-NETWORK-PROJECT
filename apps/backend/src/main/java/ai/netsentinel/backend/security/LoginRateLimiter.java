package ai.netsentinel.backend.security;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import ai.netsentinel.backend.config.AppProperties;

/** Bounded in-memory login throttling. Suitable for the single-node deployment; not a distributed limiter. */
@Component
public class LoginRateLimiter {

    private static final int MAX_ATTEMPTS = 8;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final AppProperties properties;

    public LoginRateLimiter(AppProperties properties) {
        this.properties = properties;
    }

    public boolean allow(String key) {
        Instant now = Instant.now();
        Deque<Instant> queue = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && queue.peekFirst().isBefore(now.minus(WINDOW))) {
                queue.pollFirst();
            }
            return queue.size() < MAX_ATTEMPTS;
        }
    }

    public void recordFailure(String key) {
        Deque<Instant> queue = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            queue.addLast(Instant.now());
            if (attempts.size() > 10_000) {
                attempts.clear();
            }
        }
    }

    public void clear(String key) {
        attempts.remove(key);
    }

    public Duration window() {
        return WINDOW;
    }

    public int maxAttempts() {
        return MAX_ATTEMPTS;
    }

    public boolean devSeed() {
        return properties.devSeed();
    }
}
