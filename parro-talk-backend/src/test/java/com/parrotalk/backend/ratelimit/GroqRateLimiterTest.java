package com.parrotalk.backend.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GroqRateLimiterTest {

    private static class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advanceMillis(long millis) {
            current.updateAndGet(t -> t.plusMillis(millis));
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
    void enforcesMinIntervalAndRejectsWhenWaitExceedsBudget() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T00:00:00Z"));
        GroqRateLimiter limiter = new GroqRateLimiter(clock);
        limiter.configureLimits(3000L, 12, 100L);

        assertThat(limiter.tryAcquireSlot()).isTrue();
        limiter.releaseSlot();

        // Immediate retry needs 3000ms > 100ms maxWaitMs -> returns false without blocking 3s
        assertThat(limiter.tryAcquireSlot()).isFalse();

        // Advance clock past minIntervalMs -> allowed
        clock.advanceMillis(3000L);
        assertThat(limiter.tryAcquireSlot()).isTrue();
        limiter.releaseSlot();
    }

    @Test
    void enforcesMaxRpmSlidingWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T00:00:00Z"));
        GroqRateLimiter limiter = new GroqRateLimiter(clock);
        limiter.configureLimits(0L, 2, 50L);

        assertThat(limiter.tryAcquireSlot()).isTrue();
        limiter.releaseSlot();

        clock.advanceMillis(1000L);
        assertThat(limiter.tryAcquireSlot()).isTrue();
        limiter.releaseSlot();

        // 3rd call within 60s window exceeds maxRpm=2 and wait (~59s) > 50ms
        clock.advanceMillis(1000L);
        assertThat(limiter.tryAcquireSlot()).isFalse();

        // Advance past 60s from the first call -> slot opens
        clock.advanceMillis(59_000L);
        assertThat(limiter.tryAcquireSlot()).isTrue();
        limiter.releaseSlot();
    }
}
