package ai.netsentinel.backend.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Deque;
import java.util.Map;

import org.springframework.stereotype.Component;

/** Bounded in-memory login throttling. Suitable for the single-node deployment; not a distributed limiter. */
@Component
public class LoginRateLimiter {

    private static final int MAX_ATTEMPTS = 8;
    private static final int MAX_KEYS = 10_000;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Map<String, Deque<Instant>> attempts = new HashMap<>();
    private final Clock clock;
    private final Object lock = new Object();

    public LoginRateLimiter() {
        this(Clock.systemUTC());
    }

    LoginRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Atomically reserves an attempt before authentication, preventing concurrent check/record races. */
    public boolean allow(String key) {
        return allow(key, clock.instant());
    }

    boolean allow(String key, Instant now) {
        String normalizedKey = key == null ? "" : key.trim().toLowerCase(java.util.Locale.ROOT);
        synchronized (lock) {
            prune(now);
            Deque<Instant> queue = attempts.get(normalizedKey);
            if (queue != null && queue.size() >= MAX_ATTEMPTS) {
                return false;
            }
            if (queue == null) {
                if (attempts.size() >= MAX_KEYS) {
                    evictOldestKey();
                }
                queue = new ArrayDeque<>();
                attempts.put(normalizedKey, queue);
            }
            queue.addLast(now);
            return true;
        }
    }

    public void clear(String key) {
        if (key == null) return;
        synchronized (lock) {
            attempts.remove(key.trim().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public Duration window() {
        return WINDOW;
    }

    public int maxAttempts() {
        return MAX_ATTEMPTS;
    }

    private void prune(Instant now) {
        Instant cutoff = now.minus(WINDOW);
        Iterator<Map.Entry<String, Deque<Instant>>> iterator = attempts.entrySet().iterator();
        while (iterator.hasNext()) {
            Deque<Instant> queue = iterator.next().getValue();
            while (!queue.isEmpty() && !queue.peekFirst().isAfter(cutoff)) {
                queue.removeFirst();
            }
            if (queue.isEmpty()) {
                iterator.remove();
            }
        }
    }

    private void evictOldestKey() {
        String oldestKey = null;
        Instant oldestAttempt = null;
        for (Map.Entry<String, Deque<Instant>> entry : attempts.entrySet()) {
            Instant first = entry.getValue().peekFirst();
            if (oldestAttempt == null || first.isBefore(oldestAttempt)) {
                oldestAttempt = first;
                oldestKey = entry.getKey();
            }
        }
        if (oldestKey != null) {
            attempts.remove(oldestKey);
        }
    }
}
