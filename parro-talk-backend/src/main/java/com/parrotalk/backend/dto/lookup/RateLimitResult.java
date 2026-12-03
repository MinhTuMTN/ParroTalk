package com.parrotalk.backend.dto.lookup;

/**
 * Outcome of a vocabulary lookup rate-limit check.
 *
 * @param allowed           {@code true} if the request is permitted under configured quotas
 * @param retryAfterSeconds suggested wait time in seconds when rate-limited ({@code 0} when allowed)
 * @author MinhTuMTN
 */
public record RateLimitResult(
        boolean allowed,
        long retryAfterSeconds
) {}
