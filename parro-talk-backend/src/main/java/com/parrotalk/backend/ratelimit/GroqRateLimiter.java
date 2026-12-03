package com.parrotalk.backend.ratelimit;

import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Global coordinator for Groq API calls.
 * Serializes concurrent calls with a fair {@link Semaphore}, enforces a minimum interval
 * between consecutive calls, and bounds calls per rolling 60-second window.
 *
 * @author MinhTuMTN
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class GroqRateLimiter {

    /** Rolling rate-limit window duration in seconds */
    private static final long ROLLING_WINDOW_SECONDS = 60L;

    /** Clock used for interval and rolling-window timing */
    private final Clock clock;

    /** Minimum delay in milliseconds between consecutive Groq API calls */
    @Value("${application.vocab-lookup.groq.min-interval-ms:3000}")
    private long minIntervalMs = 3000L;

    /** Maximum permitted Groq API requests within the rolling 60-second window */
    @Value("${application.vocab-lookup.groq.max-rpm:12}")
    private int maxRpm = 12;

    /** Maximum time in milliseconds a caller waits for a slot before falling back */
    @Value("${application.vocab-lookup.groq.max-wait-ms:8000}")
    private long maxWaitMs = 8000L;

    /** Fair single-permit semaphore serializing active Groq calls */
    private final Semaphore semaphore = new Semaphore(1, true);

    /** Timestamps of accepted Groq calls inside the rolling 60-second window */
    private final Deque<Instant> recentCalls = new ArrayDeque<>();

    /** Guard lock synchronizing access to {@link #recentCalls} and {@link #lastCallTime} */
    private final Object stateLock = new Object();

    /** Timestamp of the most recent call start or completion */
    private Instant lastCallTime;

    /**
     * Clamps configured pacing parameters to valid non-negative/positive bounds after injection.
     */
    @PostConstruct
    void init() {
        configureLimits(this.minIntervalMs, this.maxRpm, this.maxWaitMs);
    }

    /**
     * Attempts to acquire an execution slot within {@link #maxWaitMs}.
     * Callers MUST invoke {@link #releaseSlot()} in a {@code finally} block if this returns {@code true}.
     *
     * @return {@code true} if a Groq execution slot was acquired, {@code false} if budget was exceeded
     */
    public boolean tryAcquireSlot() {
        long deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxWaitMs);
        boolean acquiredPermit = false;
        try {
            acquiredPermit = semaphore.tryAcquire(maxWaitMs, TimeUnit.MILLISECONDS);
            if (!acquiredPermit) {
                log.warn("GroqRateLimiter semaphore wait exceeded {} ms; falling back.", maxWaitMs);
                return false;
            }

            while (true) {
                long remainingWaitMs = Math.max(0L, TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime()));
                long sleepNeededMs;
                synchronized (stateLock) {
                    Instant now = clock.instant();
                    pruneExpiredCalls(now);

                    // Enforce minimum cooldown since the previous call
                    long intervalWaitMs = 0L;
                    if (lastCallTime != null && minIntervalMs > 0L) {
                        long elapsedMs = Duration.between(lastCallTime, now).toMillis();
                        if (elapsedMs < minIntervalMs) {
                            intervalWaitMs = minIntervalMs - elapsedMs;
                        }
                    }

                    // Enforce rolling 60-second RPM cap
                    long rpmWaitMs = 0L;
                    if (recentCalls.size() >= maxRpm) {
                        Instant oldest = recentCalls.peekFirst();
                        if (oldest != null) {
                            rpmWaitMs = Math.max(
                                    0L,
                                    Duration.between(now, oldest.plusSeconds(ROLLING_WINDOW_SECONDS)).toMillis());
                        }
                    }

                    sleepNeededMs = Math.max(intervalWaitMs, rpmWaitMs);
                    if (sleepNeededMs <= 0L) {
                        recentCalls.addLast(now);
                        lastCallTime = now;
                        return true;
                    }
                }

                // Abort waiting if required cooldown exceeds remaining caller wait budget
                if (sleepNeededMs > remainingWaitMs || remainingWaitMs <= 0L) {
                    log.warn("GroqRateLimiter required wait {} ms exceeds remaining budget {} ms; falling back.",
                            sleepNeededMs, remainingWaitMs);
                    semaphore.release();
                    acquiredPermit = false;
                    return false;
                }

                Thread.sleep(Math.min(sleepNeededMs, remainingWaitMs));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (acquiredPermit) {
                semaphore.release();
            }
            return false;
        }
    }

    /**
     * Releases the acquired execution slot and updates the last call completion timestamp.
     */
    public void releaseSlot() {
        synchronized (stateLock) {
            lastCallTime = clock.instant();
        }
        semaphore.release();
    }

    /**
     * Package-private helper for configuring pacing bounds (used by {@link #init()} and unit tests).
     *
     * @param minIntervalMs minimum interval between calls in milliseconds
     * @param maxRpm        maximum requests per rolling 60-second window
     * @param maxWaitMs     maximum wait budget in milliseconds
     */
    void configureLimits(long minIntervalMs, int maxRpm, long maxWaitMs) {
        this.minIntervalMs = Math.max(0L, minIntervalMs);
        this.maxRpm = Math.max(1, maxRpm);
        this.maxWaitMs = Math.max(0L, maxWaitMs);
    }

    /**
     * Evicts call timestamps older than {@link #ROLLING_WINDOW_SECONDS} from {@link #recentCalls}.
     *
     * @param now current instant (must be called under {@link #stateLock})
     */
    private void pruneExpiredCalls(Instant now) {
        Instant windowStart = now.minusSeconds(ROLLING_WINDOW_SECONDS);
        while (!recentCalls.isEmpty() && !recentCalls.peekFirst().isAfter(windowStart)) {
            recentCalls.removeFirst();
        }
    }
}
