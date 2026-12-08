package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import com.parrotalk.backend.service.CustomListQuestionQuotaService.GenerationJobSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class CustomListQuestionQuotaServiceTest {

    private static Clock mutableClock(AtomicReference<Instant> instantRef) {
        return new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instantRef.get();
            }
        };
    }

    @Test
    void dailyQuotaShouldConsumeEnforceLimitAndRefund() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        props.setDailyCallLimitPerUser(2);

        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-08T00:00:00Z"));
        CustomListQuestionQuotaService service = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), null, mutableClock(now));

        UUID userId = UUID.randomUUID();
        assertThat(service.getDailyCallsRemaining(userId)).isEqualTo(2);
        assertThat(service.tryConsumeDailyCall(userId)).isTrue();
        assertThat(service.tryConsumeDailyCall(userId)).isTrue();
        assertThat(service.tryConsumeDailyCall(userId)).isFalse();
        assertThat(service.getDailyCallsUsed(userId)).isEqualTo(2);
        assertThat(service.getDailyCallsRemaining(userId)).isEqualTo(0);

        service.refundDailyCall(userId);
        assertThat(service.getDailyCallsRemaining(userId)).isEqualTo(1);
        assertThat(service.tryConsumeDailyCall(userId)).isTrue();
    }

    @Test
    void cooldownShouldBlockRapidTriggersUntilExpired() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        props.setCooldownSecondsBetweenTriggers(15L);

        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-08T00:00:00Z"));
        CustomListQuestionQuotaService service = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), null, mutableClock(now));

        UUID userId = UUID.randomUUID();
        UUID listId = UUID.randomUUID();

        assertThat(service.tryAcquireCooldown(userId, listId)).isTrue();
        assertThat(service.tryAcquireCooldown(userId, listId)).isFalse();
        assertThat(service.getCooldownRemainingSeconds(userId, listId)).isEqualTo(15L);

        now.set(now.get().plusSeconds(16));
        assertThat(service.getCooldownRemainingSeconds(userId, listId)).isZero();
        assertThat(service.tryAcquireCooldown(userId, listId)).isTrue();
    }

    @Test
    void listLockAndSnapshotShouldSupportSingleFlightAndLifecycle() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-08T00:00:00Z"));
        CustomListQuestionQuotaService service = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), null, mutableClock(now));

        UUID listId = UUID.randomUUID();
        assertThat(service.tryAcquireListLock(listId)).isTrue();
        assertThat(service.isListLocked(listId)).isTrue();
        assertThat(service.tryAcquireListLock(listId)).isFalse();

        service.saveJobSnapshot(listId, GenerationJobSnapshot.builder()
                .state("RUNNING")
                .plannedCalls(1)
                .completedCalls(0)
                .startedAt(LocalDateTime.now())
                .build());
        assertThat(service.getJobSnapshot(listId)).isNotNull();
        assertThat(service.getJobSnapshot(listId).getState()).isEqualTo("RUNNING");

        service.releaseListLock(listId);
        assertThat(service.isListLocked(listId)).isFalse();
        assertThat(service.tryAcquireListLock(listId)).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldFallbackGracefullyWhenRedisOpsNullOrThrowing() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        props.setDailyCallLimitPerUser(3);

        StringRedisTemplate nullOpsRedis = mock(StringRedisTemplate.class);
        when(nullOpsRedis.opsForValue()).thenReturn(null);

        CustomListQuestionQuotaService nullOpsService = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), nullOpsRedis);
        UUID userId = UUID.randomUUID();
        UUID listId = UUID.randomUUID();
        assertThat(nullOpsService.tryConsumeDailyCall(userId)).isTrue();
        assertThat(nullOpsService.tryAcquireListLock(listId)).isTrue();

        StringRedisTemplate failingRedis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> failingOps = mock(ValueOperations.class);
        when(failingRedis.opsForValue()).thenReturn(failingOps);
        when(failingOps.increment(org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new RuntimeException("Redis down"));
        when(failingOps.get(org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new RuntimeException("Redis down"));

        CustomListQuestionQuotaService failingService = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), failingRedis);
        assertThat(failingService.tryConsumeDailyCall(userId)).isTrue();
        assertThat(failingService.getDailyCallsUsed(userId)).isEqualTo(1);
    }

    @Test
    void dailyQuotaShouldResetAtVietnamMidnightBoundary() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        props.setDailyCallLimitPerUser(1);

        // 16:59:59 UTC == 23:59:59 Asia/Ho_Chi_Minh
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-08T16:59:59Z"));
        CustomListQuestionQuotaService service = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), null, mutableClock(now));
        UUID userId = UUID.randomUUID();

        assertThat(service.tryConsumeDailyCall(userId)).isTrue();
        assertThat(service.tryConsumeDailyCall(userId)).isFalse();

        // 17:00:01 UTC == 00:00:01 Asia/Ho_Chi_Minh (next VN day -> quota resets!)
        now.set(Instant.parse("2026-12-08T17:00:01Z"));
        assertThat(service.getDailyCallsRemaining(userId)).isEqualTo(1);
        assertThat(service.tryConsumeDailyCall(userId)).isTrue();
    }

    @Test
    void tokenLockReleaseShouldNotReleaseAnotherOwnersLock() {
        CustomListQuestionProperties props = new CustomListQuestionProperties();
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-08T00:00:00Z"));
        CustomListQuestionQuotaService service = new CustomListQuestionQuotaService(
                props, new ObjectMapper(), null, mutableClock(now));
        UUID listId = UUID.randomUUID();

        String tokenA = service.tryAcquireListLockWithToken(listId);
        assertThat(tokenA).isNotBlank();
        assertThat(service.tryAcquireListLockWithToken(listId)).isNull();

        // Advance past LOCK_TTL (180s) -> owner B acquires a new token
        now.set(now.get().plusSeconds(181));
        String tokenB = service.tryAcquireListLockWithToken(listId);
        assertThat(tokenB).isNotBlank().isNotEqualTo(tokenA);

        // Stale release with tokenA must NOT release owner B's lock
        service.releaseListLock(listId, tokenA);
        assertThat(service.isListLocked(listId)).isTrue();

        // Releasing with tokenB unlocks cleanly
        service.releaseListLock(listId, tokenB);
        assertThat(service.isListLocked(listId)).isFalse();
    }
}
