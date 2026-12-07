package com.parrotalk.backend.ielts.service;

import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.dto.ielts.IeltsQuotaStatusDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.repository.IeltsWritingSubmissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Controls daily role-based IELTS grading quotas, auxiliary Vision/coaching call limits,
 * SHA-256 content-hash deduplication, and per-user in-flight grading locks.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class IeltsWritingQuotaService {

    private final IeltsWritingProperties properties;
    private final IeltsWritingSubmissionRepository submissionRepository;
    private final Clock clock;

    private final ConcurrentHashMap<UUID, Boolean> inFlightUsers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> auxiliaryCallsByUserDay = new ConcurrentHashMap<>();

    public IeltsQuotaStatusDto getQuotaStatus(User user) {
        ZoneId zone = resolveZone();
        ZonedDateTime nowZoned = ZonedDateTime.ofInstant(clock.instant(), zone);
        ZonedDateTime startOfDay = nowZoned.toLocalDate().atStartOfDay(zone);
        ZonedDateTime nextReset = startOfDay.plusDays(1);

        int limit = resolveDailyLimit(user != null ? user.getRole() : Role.USER);
        boolean unlimited = limit < 0;
        LocalDateTime cutoffLocal = startOfDay.withZoneSameInstant(clock.getZone()).toLocalDateTime();
        long usedToday = (user != null && user.getId() != null)
                ? submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(
                user.getId(), cutoffLocal)
                : 0L;
        long remaining = unlimited ? -1L : Math.max(0L, limit - usedToday);

        return IeltsQuotaStatusDto.builder()
                .usedToday(usedToday)
                .dailyLimit(limit)
                .remainingToday(remaining)
                .unlimited(unlimited)
                .timezone(zone.getId())
                .resetsAt(nextReset.toOffsetDateTime().toString())
                .build();
    }

    public void assertWithinDailyQuota(User user) {
        assertWithinDailyQuota(user, 1);
    }

    public void assertWithinDailyQuota(User user, int requiredUnits) {
        int units = Math.max(1, requiredUnits);
        IeltsQuotaStatusDto status = getQuotaStatus(user);
        if (!status.isUnlimited() && (status.getUsedToday() + units) > status.getDailyLimit()) {
            ZoneId zone = resolveZone();
            ZonedDateTime nowZoned = ZonedDateTime.ofInstant(clock.instant(), zone);
            ZonedDateTime nextReset = nowZoned.toLocalDate().atStartOfDay(zone).plusDays(1);
            long retryAfter = Math.max(60L, Duration.between(nowZoned, nextReset).getSeconds());
            String message = units > 1
                    ? "Cần tối thiểu " + units + " lượt chấm IELTS cho bài này, bạn chỉ còn "
                            + status.getRemainingToday() + "/" + status.getDailyLimit() + " lượt hôm nay."
                    : "Bạn đã dùng hết " + status.getDailyLimit() + " lượt chấm IELTS hôm nay ("
                            + status.getUsedToday() + "/" + status.getDailyLimit() + ").";
            throw new RateLimitExceededException(retryAfter, message);
        }
    }

    /**
     * Protects Vision chart extraction and uncached Band 8+ coaching endpoints from spam/abuse.
     */
    public void assertAndRecordAuxiliaryCall(User user) {
        if (user == null || user.getId() == null) {
            return;
        }
        Role role = user.getRole();
        if (role == Role.ADMIN || resolveDailyLimit(role) < 0) {
            return;
        }
        int baseLimit = Math.max(1, resolveDailyLimit(role));
        int auxLimit = role == Role.PRO_USER ? Math.max(40, baseLimit * 2) : Math.max(10, baseLimit * 2);

        ZoneId zone = resolveZone();
        LocalDate today = ZonedDateTime.ofInstant(clock.instant(), zone).toLocalDate();
        String key = user.getId() + ":" + today;

        // Opportunistic cleanup of stale day buckets if map grows large
        if (auxiliaryCallsByUserDay.size() > 5000) {
            String todaySuffix = ":" + today;
            auxiliaryCallsByUserDay.keySet().removeIf(k -> !k.endsWith(todaySuffix));
        }

        AtomicInteger counter = auxiliaryCallsByUserDay.computeIfAbsent(key, k -> new AtomicInteger(0));
        int current = counter.incrementAndGet();
        if (current > auxLimit) {
            counter.decrementAndGet();
            ZonedDateTime nowZoned = ZonedDateTime.ofInstant(clock.instant(), zone);
            ZonedDateTime nextReset = today.plusDays(1).atStartOfDay(zone);
            long retryAfter = Math.max(60L, Duration.between(nowZoned, nextReset).getSeconds());
            throw new RateLimitExceededException(
                    retryAfter,
                    "Bạn đã đạt giới hạn " + auxLimit + " lượt tạo dàn ý / phân tích ảnh biểu đồ AI trong ngày.");
        }
    }

    public void acquireInFlightLock(UUID userId) {
        if (userId == null) {
            return;
        }
        if (inFlightUsers.putIfAbsent(userId, Boolean.TRUE) != null) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_GRADING_IN_PROGRESS.getMessage(),
                    ErrorCode.IELTS_GRADING_IN_PROGRESS.name(),
                    ErrorCode.IELTS_GRADING_IN_PROGRESS.getHttpStatus());
        }
    }

    public void releaseInFlightLock(UUID userId) {
        if (userId != null) {
            inFlightUsers.remove(userId);
        }
    }

    public String computeContentHash(UUID promptId, String essayText, String feedbackLanguage) {
        String canonicalEssay = StringUtils.defaultString(essayText)
                .trim()
                .replaceAll("\\s+", " ");
        String payload = (promptId != null ? promptId.toString() : "")
                + "|" + StringUtils.defaultIfBlank(feedbackLanguage, "vi")
                + "|" + canonicalEssay;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public int resolveDailyLimit(Role role) {
        IeltsWritingProperties.QuotaProperties q = properties.getQuota();
        if (role == Role.ADMIN) {
            return q.getAdminDailyLimit();
        }
        if (role == Role.PRO_USER) {
            return q.getProUserDailyLimit();
        }
        return q.getUserDailyLimit();
    }

    private ZoneId resolveZone() {
        String tz = properties.getQuota() != null ? properties.getQuota().getTimezone() : "Asia/Bangkok";
        try {
            return ZoneId.of(StringUtils.defaultIfBlank(tz, "Asia/Bangkok"));
        } catch (Exception e) {
            return ZoneId.of("Asia/Bangkok");
        }
    }
}
