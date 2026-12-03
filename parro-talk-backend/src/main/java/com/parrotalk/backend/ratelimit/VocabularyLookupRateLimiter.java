package com.parrotalk.backend.ratelimit;

import com.parrotalk.backend.dto.lookup.RateLimitResult;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-user sliding-window rate limiter applied ONLY to vocabulary lookup cache misses
 * (raw DB curation or external crawl + AI curation). Cache hits bypass this limiter.
 *
 * @author MinhTuMTN
 */
@Component
@RequiredArgsConstructor
public class VocabularyLookupRateLimiter {

    /** Duration of the short sliding window in seconds (1 minute) */
    private static final long MINUTE_WINDOW_SECONDS = 60L;

    /** Duration of the long sliding window in seconds (1 hour) */
    private static final long HOUR_WINDOW_SECONDS = 3_600L;

    /** Interval in seconds between periodic sweeps that evict inactive user buckets */
    private static final long CLEANUP_INTERVAL_SECONDS = 600L;

    /** Clock used for sliding-window timestamps and expiration checks */
    private final Clock clock;

    /** Maximum cache-miss lookups permitted per user per minute */
    @Value("${application.vocab-lookup.rate-limit.max-per-minute:5}")
    private int maxPerMinute = 5;

    /** Maximum cache-miss lookups permitted per user per hour */
    @Value("${application.vocab-lookup.rate-limit.max-per-hour:60}")
    private int maxPerHour = 60;

    /** Per-user request timestamps within the active 1-hour sliding window */
    private final ConcurrentHashMap<UUID, Deque<Instant>> userRequests = new ConcurrentHashMap<>();

    /** Next scheduled timestamp for sweeping expired user entries from {@link #userRequests} */
    private final AtomicReference<Instant> nextCleanupAt = new AtomicReference<>();

    /**
     * Clamps configured rate limits to valid positive bounds after property injection.
     */
    @PostConstruct
    void init() {
        configureLimits(this.maxPerMinute, this.maxPerHour);
    }

    /**
     * Attempts to consume one lookup quota unit for the given user.
     *
     * @param userId authenticated user ID
     * @return {@link RateLimitResult} indicating whether the request is allowed or when to retry
     */
    public RateLimitResult tryConsume(UUID userId) {
        if (userId == null) {
            return new RateLimitResult(false, MINUTE_WINDOW_SECONDS);
        }

        Instant now = clock.instant();
        // Periodically evict inactive user buckets so userRequests cannot grow without bound
        cleanupExpiredEntriesIfDue(now);

        Instant oneHourAgo = now.minusSeconds(HOUR_WINDOW_SECONDS);
        Instant oneMinuteAgo = now.minusSeconds(MINUTE_WINDOW_SECONDS);

        Deque<Instant> timestamps = userRequests.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            // Prune timestamps older than the 1-hour window
            pruneExpiredTimestamps(timestamps, oneHourAgo);

            // Count requests in the 1-hour and 1-minute windows
            int countLastHour = timestamps.size();
            int countLastMinute = 0;
            Instant oldestInMinute = null;
            for (Instant ts : timestamps) {
                if (ts.isAfter(oneMinuteAgo)) {
                    countLastMinute++;
                    if (oldestInMinute == null) {
                        oldestInMinute = ts;
                    }
                }
            }

            // Compute maximum retry-after delay if either the minute or hour limit is reached
            long retryAfter = 0L;
            if (countLastMinute >= maxPerMinute && oldestInMinute != null) {
                long sec = ceilSecondsBetween(now, oldestInMinute.plusSeconds(MINUTE_WINDOW_SECONDS));
                retryAfter = Math.max(retryAfter, sec);
            }
            if (countLastHour >= maxPerHour) {
                Instant oldestInHour = timestamps.peekFirst();
                if (oldestInHour != null) {
                    long sec = ceilSecondsBetween(now, oldestInHour.plusSeconds(HOUR_WINDOW_SECONDS));
                    retryAfter = Math.max(retryAfter, sec);
                }
            }

            if (retryAfter > 0L) {
                return new RateLimitResult(false, retryAfter);
            }

            // Record the accepted request timestamp
            timestamps.addLast(now);
            return new RateLimitResult(true, 0L);
        }
    }

    /**
     * Package-private helper for configuring positive rate limits (used by {@link #init()} and unit tests).
     *
     * @param maxPerMinute maximum requests per minute
     * @param maxPerHour   maximum requests per hour
     */
    void configureLimits(int maxPerMinute, int maxPerHour) {
        this.maxPerMinute = Math.max(1, maxPerMinute);
        this.maxPerHour = Math.max(1, maxPerHour);
    }

    /**
     * Package-private helper returning the number of currently tracked user buckets (for testing cleanup).
     *
     * @return current size of {@link #userRequests}
     */
    int trackedUserCount() {
        return userRequests.size();
    }

    /**
     * Sweeps and atomically removes user buckets whose timestamps have all expired past the 1-hour window.
     *
     * @param now current instant
     */
    private void cleanupExpiredEntriesIfDue(Instant now) {
        Instant scheduled = nextCleanupAt.get();
        if (scheduled == null) {
            nextCleanupAt.compareAndSet(null, now.plusSeconds(CLEANUP_INTERVAL_SECONDS));
            return;
        }
        if (now.isBefore(scheduled)) {
            return;
        }
        if (!nextCleanupAt.compareAndSet(scheduled, now.plusSeconds(CLEANUP_INTERVAL_SECONDS))) {
            return;
        }

        Instant oneHourAgo = now.minusSeconds(HOUR_WINDOW_SECONDS);
        for (UUID key : userRequests.keySet()) {
            // Atomically prune and remove the bucket if empty to avoid racing with computeIfAbsent
            userRequests.computeIfPresent(key, (id, deque) -> {
                synchronized (deque) {
                    pruneExpiredTimestamps(deque, oneHourAgo);
                    return deque.isEmpty() ? null : deque;
                }
            });
        }
    }

    /**
     * Removes timestamps at or before the expiration cutoff from the front of the deque.
     *
     * @param timestamps user timestamp deque (must be externally synchronized)
     * @param cutoff     exclusive lower bound for active timestamps
     */
    private static void pruneExpiredTimestamps(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }

    /**
     * Computes the ceiling number of seconds between two instants (at least 1 second).
     *
     * @param from start instant
     * @param to   end instant
     * @return positive number of seconds rounded up
     */
    private static long ceilSecondsBetween(Instant from, Instant to) {
        long millis = Duration.between(from, to).toMillis();
        if (millis <= 0L) {
            return 1L;
        }
        return (millis + 999L) / 1000L;
    }
}
