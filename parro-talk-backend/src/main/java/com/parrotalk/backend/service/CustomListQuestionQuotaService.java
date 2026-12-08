package com.parrotalk.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Manages daily per-user AI call quotas, trigger cooldowns, single-flight list locks,
 * and live generation job status snapshots backed by Redis with safe in-memory fallback.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
public class CustomListQuestionQuotaService {

    private static final String QUOTA_KEY_PREFIX = "custom-list:ai-quota:";
    private static final String COOLDOWN_KEY_PREFIX = "custom-list:ai-cooldown:";
    private static final String LOCK_KEY_PREFIX = "custom-list:ai-lock:";
    private static final String JOB_KEY_PREFIX = "custom-list:ai-job:";

    private static final ZoneId QUOTA_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Duration QUOTA_TTL = Duration.ofHours(48);
    private static final Duration LOCK_TTL = Duration.ofSeconds(180);
    private static final Duration JOB_SNAPSHOT_TTL = Duration.ofMinutes(30);

    private final CustomListQuestionProperties properties;
    private final ObjectMapper objectMapper;
    @Nullable
    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    private final Map<String, AtomicInteger> inMemoryDailyCounts = new ConcurrentHashMap<>();
    private final Map<String, Instant> inMemoryCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, LockEntry> inMemoryLocks = new ConcurrentHashMap<>();
    private final Map<UUID, ExpiringSnapshot> inMemorySnapshots = new ConcurrentHashMap<>();

    private record LockEntry(String token, Instant expiresAt) {}

    @Autowired
    public CustomListQuestionQuotaService(
            CustomListQuestionProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) @Nullable StringRedisTemplate redisTemplate,
            @Autowired(required = false) @Nullable Clock clock) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public CustomListQuestionQuotaService(
            CustomListQuestionProperties properties,
            ObjectMapper objectMapper,
            @Nullable StringRedisTemplate redisTemplate) {
        this(properties, objectMapper, redisTemplate, Clock.systemUTC());
    }

    public int getDailyCallsUsed(UUID userId) {
        if (userId == null) {
            return 0;
        }
        String key = quotaKey(userId);
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                String raw = ops.get(key);
                if (raw != null) {
                    return Math.max(0, Integer.parseInt(raw.trim()));
                }
                return 0;
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable reading daily quota, using in-memory fallback: {}", ex.getMessage());
            }
        }
        AtomicInteger counter = inMemoryDailyCounts.get(key);
        return counter != null ? Math.max(0, counter.get()) : 0;
    }

    public int getDailyCallsRemaining(UUID userId) {
        int limit = properties.effectiveDailyCallLimit();
        int used = getDailyCallsUsed(userId);
        return Math.max(0, limit - used);
    }

    public boolean tryConsumeDailyCall(UUID userId) {
        if (userId == null) {
            return false;
        }
        int limit = properties.effectiveDailyCallLimit();
        String key = quotaKey(userId);
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                Long next = ops.increment(key);
                if (next != null) {
                    if (next == 1L) {
                        redisTemplate.expire(key, QUOTA_TTL);
                    }
                    if (next <= limit) {
                        return true;
                    }
                    ops.decrement(key);
                    return false;
                }
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable incrementing daily quota, using in-memory fallback: {}", ex.getMessage());
            }
        }

        AtomicInteger counter = inMemoryDailyCounts.computeIfAbsent(key, k -> new AtomicInteger(0));
        while (true) {
            int current = counter.get();
            if (current >= limit) {
                return false;
            }
            if (counter.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    public void refundDailyCall(UUID userId) {
        if (userId == null) {
            return;
        }
        String key = quotaKey(userId);
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                Long next = ops.decrement(key);
                if (next != null && next < 0L) {
                    ops.set(key, "0", QUOTA_TTL);
                }
                return;
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable refunding daily quota, using in-memory fallback: {}", ex.getMessage());
            }
        }

        AtomicInteger counter = inMemoryDailyCounts.get(key);
        if (counter != null) {
            counter.updateAndGet(v -> Math.max(0, v - 1));
        }
    }

    public long getCooldownRemainingSeconds(UUID userId, UUID listId) {
        if (userId == null || listId == null || properties.effectiveCooldownSeconds() <= 0L) {
            return 0L;
        }
        String key = cooldownKey(userId, listId);
        if (redisTemplate != null && safeValueOps() != null) {
            try {
                Long ttlSeconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
                if (ttlSeconds != null && ttlSeconds > 0L) {
                    return ttlSeconds;
                }
                if (Boolean.TRUE.equals(redisTemplate.hasKey(key))) {
                    return 1L;
                }
                return 0L;
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable reading cooldown, using in-memory fallback: {}", ex.getMessage());
            }
        }

        Instant until = inMemoryCooldowns.get(key);
        if (until == null) {
            return 0L;
        }
        Instant now = clock.instant();
        if (!now.isBefore(until)) {
            inMemoryCooldowns.remove(key, until);
            return 0L;
        }
        return Math.max(1L, Duration.between(now, until).toSeconds());
    }

    public boolean tryAcquireCooldown(UUID userId, UUID listId) {
        long cooldownSeconds = properties.effectiveCooldownSeconds();
        if (userId == null || listId == null) {
            return false;
        }
        if (cooldownSeconds <= 0L) {
            return true;
        }
        String key = cooldownKey(userId, listId);
        Duration ttl = Duration.ofSeconds(cooldownSeconds);
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                Boolean acquired = ops.setIfAbsent(key, "1", ttl);
                if (acquired != null) {
                    return acquired;
                }
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable acquiring cooldown, using in-memory fallback: {}", ex.getMessage());
            }
        }

        Instant now = clock.instant();
        Instant existing = inMemoryCooldowns.get(key);
        if (existing != null && now.isBefore(existing)) {
            return false;
        }
        inMemoryCooldowns.put(key, now.plus(ttl));
        return true;
    }

    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    public boolean tryAcquireListLock(UUID listId) {
        return tryAcquireListLockWithToken(listId) != null;
    }

    @Nullable
    public String tryAcquireListLockWithToken(UUID listId) {
        if (listId == null) {
            return null;
        }
        String token = UUID.randomUUID().toString();
        String key = lockKey(listId);
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                Boolean acquired = ops.setIfAbsent(key, token, LOCK_TTL);
                if (acquired != null) {
                    return acquired ? token : null;
                }
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable acquiring list lock, using in-memory fallback: {}", ex.getMessage());
            }
        }

        Instant now = clock.instant();
        synchronized (inMemoryLocks) {
            LockEntry current = inMemoryLocks.get(listId);
            if (current != null && now.isBefore(current.expiresAt())) {
                return null;
            }
            inMemoryLocks.put(listId, new LockEntry(token, now.plus(LOCK_TTL)));
            return token;
        }
    }

    public void releaseListLock(UUID listId) {
        releaseListLock(listId, null);
    }

    public void releaseListLock(UUID listId, @Nullable String expectedToken) {
        if (listId == null) {
            return;
        }
        if (redisTemplate != null && safeValueOps() != null) {
            try {
                if (expectedToken != null && !expectedToken.isBlank()) {
                    redisTemplate.execute(RELEASE_LOCK_SCRIPT, Collections.singletonList(lockKey(listId)), expectedToken);
                } else {
                    redisTemplate.delete(lockKey(listId));
                }
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable releasing list lock, clearing in-memory fallback: {}", ex.getMessage());
            }
        }
        synchronized (inMemoryLocks) {
            if (expectedToken == null || expectedToken.isBlank()) {
                inMemoryLocks.remove(listId);
            } else {
                LockEntry current = inMemoryLocks.get(listId);
                if (current != null && expectedToken.equals(current.token())) {
                    inMemoryLocks.remove(listId);
                }
            }
        }
    }

    public boolean isListLocked(UUID listId) {
        if (listId == null) {
            return false;
        }
        if (redisTemplate != null && safeValueOps() != null) {
            try {
                return Boolean.TRUE.equals(redisTemplate.hasKey(lockKey(listId)));
            } catch (RuntimeException ex) {
                log.debug("Redis unavailable checking list lock, using in-memory fallback: {}", ex.getMessage());
            }
        }
        LockEntry current = inMemoryLocks.get(listId);
        if (current == null) {
            return false;
        }
        if (!clock.instant().isBefore(current.expiresAt())) {
            inMemoryLocks.remove(listId, current);
            return false;
        }
        return true;
    }

    public void saveJobSnapshot(UUID listId, GenerationJobSnapshot snapshot) {
        if (listId == null || snapshot == null) {
            return;
        }
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                String json = objectMapper.writeValueAsString(snapshot);
                ops.set(jobKey(listId), json, JOB_SNAPSHOT_TTL);
                return;
            } catch (Exception ex) {
                log.debug("Redis unavailable saving job snapshot, using in-memory fallback: {}", ex.getMessage());
            }
        }
        inMemorySnapshots.put(listId, new ExpiringSnapshot(snapshot, clock.instant().plus(JOB_SNAPSHOT_TTL)));
    }

    @Nullable
    public GenerationJobSnapshot getJobSnapshot(UUID listId) {
        if (listId == null) {
            return null;
        }
        ValueOperations<String, String> ops = safeValueOps();
        if (ops != null) {
            try {
                String json = ops.get(jobKey(listId));
                if (json != null && !json.isBlank()) {
                    return objectMapper.readValue(json, GenerationJobSnapshot.class);
                }
            } catch (Exception ex) {
                log.debug("Redis unavailable reading job snapshot, using in-memory fallback: {}", ex.getMessage());
            }
        }
        ExpiringSnapshot entry = inMemorySnapshots.get(listId);
        if (entry == null) {
            return null;
        }
        if (!clock.instant().isBefore(entry.expiresAt())) {
            inMemorySnapshots.remove(listId, entry);
            return null;
        }
        return entry.snapshot();
    }

    @Nullable
    private ValueOperations<String, String> safeValueOps() {
        if (redisTemplate == null) {
            return null;
        }
        try {
            return redisTemplate.opsForValue();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String quotaKey(UUID userId) {
        LocalDate vnDate = ZonedDateTime.ofInstant(clock.instant(), QUOTA_ZONE).toLocalDate();
        String todaySuffix = ":" + vnDate;
        if (inMemoryDailyCounts.size() > 64) {
            inMemoryDailyCounts.keySet().removeIf(k -> !k.endsWith(todaySuffix));
        }
        return QUOTA_KEY_PREFIX + userId + todaySuffix;
    }

    private static String cooldownKey(UUID userId, UUID listId) {
        return COOLDOWN_KEY_PREFIX + userId + ":" + listId;
    }

    private static String lockKey(UUID listId) {
        return LOCK_KEY_PREFIX + listId;
    }

    private static String jobKey(UUID listId) {
        return JOB_KEY_PREFIX + listId;
    }

    private record ExpiringSnapshot(GenerationJobSnapshot snapshot, Instant expiresAt) {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GenerationJobSnapshot {
        private String state;
        private int plannedCalls;
        private int completedCalls;
        private int plannedTargets;
        private int processedTargets;
        private int generatedCount;
        private String lastProviderModel;
        private String message;
        private String lastError;
        private LocalDateTime startedAt;
        private LocalDateTime finishedAt;
    }
}
