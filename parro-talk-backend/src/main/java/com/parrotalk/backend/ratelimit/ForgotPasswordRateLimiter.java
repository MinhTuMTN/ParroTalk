package com.parrotalk.backend.ratelimit;

import com.parrotalk.backend.config.PasswordResetProperties;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.exception.AuthException;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis-backed rate limiter for the forgot-password endpoint.
 * Tracks request counts per key (IP address or email) using Redis atomic increments.
 *
 * @author MinhTuMTN
 */
@Component
@Slf4j
public class ForgotPasswordRateLimiter {

    /** Redis key prefix for forgot-password rate limiting */
    private static final String KEY_PREFIX = "rate_limit:forgot_password:";

    /** Sliding/fixed expiration window in seconds (1 hour) */
    private static final long WINDOW_SECONDS = 3600L;

    /** Redis template for atomic counter increments */
    private final StringRedisTemplate redisTemplate;

    /** Maximum permitted requests per key per hour */
    private final int maxRequests;

    /**
     * Creates a new {@link ForgotPasswordRateLimiter}.
     *
     * @param redisTemplate Redis string template
     * @param properties    password reset configuration properties
     */
    public ForgotPasswordRateLimiter(StringRedisTemplate redisTemplate, PasswordResetProperties properties) {
        this.redisTemplate = redisTemplate;
        this.maxRequests = properties.getMaxRequestsPerHour();
    }

    /**
     * Checks whether the given key has exceeded the configured hourly rate limit.
     *
     * @param key an identifier such as a client IP or email address
     * @throws AuthException with {@link ErrorCode#RATE_LIMIT_EXCEEDED} if the limit is exceeded
     */
    public void checkRateLimit(String key) {
        String redisKey = KEY_PREFIX + key;
        Long count = redisTemplate.opsForValue().increment(redisKey);

        // Set TTL only when the counter is newly created
        if (count != null && count == 1) {
            redisTemplate.expire(redisKey, Duration.ofSeconds(WINDOW_SECONDS));
        }

        if (count != null && count > maxRequests) {
            log.warn("Rate limit exceeded for key: {}", maskKey(key));
            throw new AuthException(ErrorCode.RATE_LIMIT_EXCEEDED);
        }
    }

    /**
     * Masks an email or IP key for privacy-safe logging.
     *
     * @param key raw identifier key
     * @return masked identifier suitable for logs
     */
    private String maskKey(String key) {
        if (key.contains("@")) {
            int atIdx = key.indexOf('@');
            String local = key.substring(0, atIdx);
            String masked = local.length() > 2
                    ? local.substring(0, 2) + "***"
                    : local.substring(0, 1) + "***";
            return masked + key.substring(atIdx);
        }
        // IP addresses — show first octet only
        int dot = key.indexOf('.');
        return dot > 0 ? key.substring(0, dot) + ".***" : key;
    }
}
