package ai.netsentinel.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class LoginRateLimiterTest {

    private static final Instant START = Instant.parse("2026-12-11T00:00:00Z");

    @Test
    void allowsEightAttemptsThenRejectsAndNormalizesIdentity() {
        LoginRateLimiter limiter = limiter();

        for (int i = 0; i < 8; i++) {
            assertThat(limiter.allow("Admin@Example.test|127.0.0.1")).isTrue();
        }

        assertThat(limiter.allow("admin@example.test|127.0.0.1")).isFalse();
    }

    @Test
    void expiresAttemptsAtWindowBoundary() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 8; i++) {
            limiter.allow("user@example.test|127.0.0.1", START);
        }

        assertThat(limiter.allow("user@example.test|127.0.0.1", START.plus(limiter.window()))).isTrue();
    }

    @Test
    void atomicallyBoundsConcurrentAttempts() throws Exception {
        LoginRateLimiter limiter = limiter();
        int callers = 32;
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return limiter.allow("parallel@example.test|127.0.0.1");
                }));
            }
            ready.await();
            start.countDown();
            long admitted = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) admitted++;
            }
            assertThat(admitted).isEqualTo(8);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void boundsIdentityMapInsteadOfClearingAllActiveLimits() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 10_000; i++) {
            assertThat(limiter.allow("user-" + i + "@example.test|127.0.0.1")).isTrue();
        }
        assertThat(limiter.allow("user-10000@example.test|127.0.0.1")).isTrue();
        for (int i = 0; i < 7; i++) {
            assertThat(limiter.allow("user-9999@example.test|127.0.0.1")).isTrue();
        }
        assertThat(limiter.allow("user-9999@example.test|127.0.0.1")).isFalse();
        assertThat(limiter.allow("user-0@example.test|127.0.0.1")).isTrue();
    }

    private static LoginRateLimiter limiter() {
        return new LoginRateLimiter(Clock.fixed(START, ZoneOffset.UTC));
    }
}
