package com.parrotalk.backend.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.parrotalk.backend.dto.lookup.RateLimitResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class VocabularyLookupRateLimiterTest {

    private static class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advanceSeconds(long seconds) {
            current.updateAndGet(t -> t.plusSeconds(seconds));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    @Test
    void enforcesPerMinuteLimitAndRecoversAfter60Seconds() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T00:00:00Z"));
        VocabularyLookupRateLimiter limiter = new VocabularyLookupRateLimiter(clock);
        limiter.configureLimits(5, 60);
        UUID userId = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume(userId).allowed()).isTrue();
        }

        RateLimitResult blocked = limiter.tryConsume(userId);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isBetween(1L, 60L);

        // Other user is unaffected
        assertThat(limiter.tryConsume(UUID.randomUUID()).allowed()).isTrue();

        clock.advanceSeconds(61);
        assertThat(limiter.tryConsume(userId).allowed()).isTrue();
    }

    @Test
    void enforcesPerHourLimitAcrossMinutes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T00:00:00Z"));
        VocabularyLookupRateLimiter limiter = new VocabularyLookupRateLimiter(clock);
        limiter.configureLimits(5, 10);
        UUID userId = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume(userId).allowed()).isTrue();
        }
        clock.advanceSeconds(65);
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume(userId).allowed()).isTrue();
        }

        // 11th call within 1 hour blocked even if minute window has capacity after another 65s
        clock.advanceSeconds(65);
        RateLimitResult hourlyBlocked = limiter.tryConsume(userId);
        assertThat(hourlyBlocked.allowed()).isFalse();
        assertThat(hourlyBlocked.retryAfterSeconds()).isGreaterThan(3000L);

        // Advance past 1 hour from first batch
        clock.advanceSeconds(3500);
        assertThat(limiter.tryConsume(userId).allowed()).isTrue();
    }

    @Test
    void cleansUpExpiredUserBucketsAfterInactivity() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T00:00:00Z"));
        VocabularyLookupRateLimiter limiter = new VocabularyLookupRateLimiter(clock);
        limiter.configureLimits(5, 60);

        UUID staleUser = UUID.randomUUID();
        UUID activeUser = UUID.randomUUID();

        assertThat(limiter.tryConsume(staleUser).allowed()).isTrue();
        assertThat(limiter.trackedUserCount()).isEqualTo(1);

        // Advance past 1 hour so staleUser's timestamps expire and the cleanup sweep runs
        clock.advanceSeconds(3700);
        assertThat(limiter.tryConsume(activeUser).allowed()).isTrue();
        assertThat(limiter.trackedUserCount()).isEqualTo(1);
    }
}
