package com.parrotalk.backend.ielts;

import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.dto.ielts.IeltsQuotaStatusDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.ielts.service.IeltsWritingQuotaService;
import com.parrotalk.backend.repository.IeltsWritingSubmissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IeltsWritingQuotaServiceTest {

    private IeltsWritingSubmissionRepository submissionRepository;
    private IeltsWritingQuotaService quotaService;

    @BeforeEach
    void setUp() {
        IeltsWritingProperties props = new IeltsWritingProperties();
        props.getQuota().setUserDailyLimit(5);
        props.getQuota().setProUserDailyLimit(20);
        props.getQuota().setAdminDailyLimit(-1);
        props.getQuota().setTimezone("Asia/Bangkok");

        submissionRepository = mock(IeltsWritingSubmissionRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-06T08:00:00Z"), ZoneOffset.UTC);
        quotaService = new IeltsWritingQuotaService(props, submissionRepository, fixedClock);
    }

    @Test
    void enforcesRoleDailyQuotasAndRateLimitException() {
        UUID userId = UUID.randomUUID();
        User standardUser = User.builder().id(userId).email("u@test.com").fullName("U").role(Role.USER).enabled(true).build();
        when(submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(eq(userId), any()))
                .thenReturn(3L)
                .thenReturn(5L);

        IeltsQuotaStatusDto status = quotaService.getQuotaStatus(standardUser);
        assertEquals(5, status.getDailyLimit());
        assertEquals(3L, status.getUsedToday());
        assertEquals(2L, status.getRemainingToday());
        assertFalse(status.isUnlimited());

        assertThrows(RateLimitExceededException.class, () -> quotaService.assertWithinDailyQuota(standardUser));

        User proUser = User.builder().id(UUID.randomUUID()).email("p@test.com").fullName("P").role(Role.PRO_USER).enabled(true).build();
        when(submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(eq(proUser.getId()), any()))
                .thenReturn(19L);
        IeltsQuotaStatusDto proStatus = quotaService.getQuotaStatus(proUser);
        assertEquals(20, proStatus.getDailyLimit());
        assertEquals(1L, proStatus.getRemainingToday());
        quotaService.assertWithinDailyQuota(proUser);

        User adminUser = User.builder().id(UUID.randomUUID()).email("a@test.com").fullName("A").role(Role.ADMIN).enabled(true).build();
        IeltsQuotaStatusDto adminStatus = quotaService.getQuotaStatus(adminUser);
        assertTrue(adminStatus.isUnlimited());
        assertEquals(-1L, adminStatus.getRemainingToday());
        quotaService.assertWithinDailyQuota(adminUser);
    }

    @Test
    void guardsInFlightGradingAndProducesDeterministicNormalizedContentHash() {
        UUID userId = UUID.randomUUID();
        quotaService.acquireInFlightLock(userId);
        assertThrows(ParroTalkException.class, () -> quotaService.acquireInFlightLock(userId));
        quotaService.releaseInFlightLock(userId);
        quotaService.acquireInFlightLock(userId);
        quotaService.releaseInFlightLock(userId);

        UUID promptId = UUID.randomUUID();
        String hashA = quotaService.computeContentHash(promptId, "  First sentence.   Second sentence.\n", "vi");
        String hashB = quotaService.computeContentHash(promptId, "First sentence. Second sentence.", "vi");
        String hashEn = quotaService.computeContentHash(promptId, "First sentence. Second sentence.", "en");

        assertEquals(hashA, hashB);
        assertFalse(hashA.equals(hashEn));
        assertEquals(64, hashA.length());
    }

    @Test
    void enforcesMultiUnitFullTestQuotaAndAuxiliaryCallLimits() {
        UUID userId = UUID.randomUUID();
        User standardUser = User.builder().id(userId).email("u2@test.com").fullName("U2").role(Role.USER).enabled(true).build();
        when(submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(eq(userId), any()))
                .thenReturn(4L);

        // 1 unit fits (4 + 1 <= 5), but Full Test needing 2 units (4 + 2 > 5) must reject upfront
        quotaService.assertWithinDailyQuota(standardUser, 1);
        assertThrows(RateLimitExceededException.class, () -> quotaService.assertWithinDailyQuota(standardUser, 2));

        // Auxiliary quota: userDailyLimit=5 -> auxLimit = max(10, 5*2) = 10
        for (int i = 0; i < 10; i++) {
            quotaService.assertAndRecordAuxiliaryCall(standardUser);
        }
        assertThrows(RateLimitExceededException.class, () -> quotaService.assertAndRecordAuxiliaryCall(standardUser));

        User adminUser = User.builder().id(UUID.randomUUID()).email("adm@test.com").fullName("Adm").role(Role.ADMIN).enabled(true).build();
        for (int i = 0; i < 15; i++) {
            quotaService.assertAndRecordAuxiliaryCall(adminUser);
        }
    }
}
