package com.parrotalk.backend.service.settings;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.RegistrationWindowStatus;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsResponse;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsSnapshot;
import com.parrotalk.backend.dto.admin.settings.UpdateRegistrationSettingsRequest;
import com.parrotalk.backend.exception.AuthException;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.security.RegistrationDisabledOAuth2Exception;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Evaluates and updates the registration time window backed by permanently cached {@code system_settings}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RegistrationSettingsService {

    private static final int MAX_EVICT_ATTEMPTS = 3;

    private static final DateTimeFormatter UTC_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm 'UTC'")
            .withZone(ZoneOffset.UTC);

    private final SystemSettingCacheService systemSettingCacheService;
    private final Clock clock;

    /**
     * Evaluates the effective window status for the given snapshot at timestamp {@code now}.
     *
     * @param snapshot cached registration settings snapshot
     * @param now evaluation instant
     * @return computed {@link RegistrationWindowStatus}
     */
    public RegistrationWindowStatus evaluateStatus(RegistrationSettingsSnapshot snapshot, Instant now) {
        if (!snapshot.isEnabled()) {
            return RegistrationWindowStatus.DISABLED;
        }
        Instant startAt = snapshot.getStartAt();
        if (startAt != null && now.isBefore(startAt)) {
            return RegistrationWindowStatus.SCHEDULED;
        }
        Instant endAt = snapshot.getEndAt();
        if (endAt != null && now.isAfter(endAt)) {
            return RegistrationWindowStatus.EXPIRED;
        }
        return RegistrationWindowStatus.OPEN;
    }

    /**
     * Returns the current registration settings along with live window evaluation.
     *
     * @return current {@link RegistrationSettingsResponse}
     */
    public RegistrationSettingsResponse getRegistrationSettings() {
        RegistrationSettingsSnapshot snapshot = systemSettingCacheService.getRegistrationSettingsSnapshot();
        return toResponse(snapshot, clock.instant());
    }

    /**
     * Validates, persists, and immediately evicts the registration settings cache after commit.
     *
     * @param request admin update payload
     * @param adminUserId id of the admin user applying the change
     * @return updated {@link RegistrationSettingsResponse}
     */
    public RegistrationSettingsResponse updateRegistrationSettings(
            UpdateRegistrationSettingsRequest request,
            @Nullable UUID adminUserId) {
        Instant startAt = request.getStartAt();
        Instant endAt = request.getEndAt();
        if (startAt != null && endAt != null && !startAt.isBefore(endAt)) {
            throw new ParroTalkException(ErrorCode.INVALID_REGISTRATION_WINDOW);
        }

        RegistrationSettingsSnapshot saved = systemSettingCacheService.saveRegistrationSettings(
                Boolean.TRUE.equals(request.getEnabled()),
                startAt,
                endAt,
                adminUserId);
        evictRegistrationSettingsAfterCommit();

        return toResponse(saved, clock.instant());
    }

    /**
     * Ensures email/password registration is currently allowed or throws {@link AuthException}.
     */
    public void assertRegistrationOpen() {
        RegistrationSettingsSnapshot snapshot = systemSettingCacheService.getRegistrationSettingsSnapshot();
        Instant now = clock.instant();
        RegistrationWindowStatus status = evaluateStatus(snapshot, now);
        if (status == RegistrationWindowStatus.OPEN) {
            return;
        }
        Instant startAt = snapshot.getStartAt();
        if (status == RegistrationWindowStatus.SCHEDULED && startAt != null) {
            throw new AuthException(ErrorCode.REGISTRATION_DISABLED, buildScheduledClosedMessage(startAt));
        }
        throw new AuthException(ErrorCode.REGISTRATION_DISABLED);
    }

    /**
     * Ensures Google OAuth new account creation is currently allowed or throws {@link RegistrationDisabledOAuth2Exception}.
     */
    public void assertRegistrationOpenForOAuth() {
        RegistrationSettingsSnapshot snapshot = systemSettingCacheService.getRegistrationSettingsSnapshot();
        Instant now = clock.instant();
        RegistrationWindowStatus status = evaluateStatus(snapshot, now);
        if (status == RegistrationWindowStatus.OPEN) {
            return;
        }
        Instant startAt = snapshot.getStartAt();
        if (status == RegistrationWindowStatus.SCHEDULED && startAt != null) {
            throw new RegistrationDisabledOAuth2Exception(buildScheduledClosedMessage(startAt), startAt);
        }
        throw new RegistrationDisabledOAuth2Exception(ErrorCode.REGISTRATION_DISABLED.getMessage(), null);
    }

    private void evictRegistrationSettingsAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictRegistrationSettingsWithRetry();
                }
            });
            return;
        }
        evictRegistrationSettingsWithRetry();
    }

    private void evictRegistrationSettingsWithRetry() {
        RuntimeException lastException = null;
        for (int attempt = 1; attempt <= MAX_EVICT_ATTEMPTS; attempt++) {
            try {
                systemSettingCacheService.evictRegistrationSettingsCache();
                return;
            } catch (RuntimeException ex) {
                lastException = ex;
                log.warn("Attempt {}/{} failed to evict permanent registration settings cache: {}",
                        attempt, MAX_EVICT_ATTEMPTS, ex.getMessage());
            }
        }
        log.error("Critical: failed to evict permanent registration settings cache after {} attempts.",
                MAX_EVICT_ATTEMPTS, lastException);
        throw new ParroTalkException(ErrorCode.SYSTEM_SETTINGS_CACHE_EVICT_FAILED);
    }

    private RegistrationSettingsResponse toResponse(RegistrationSettingsSnapshot snapshot, Instant now) {
        RegistrationWindowStatus status = evaluateStatus(snapshot, now);
        return RegistrationSettingsResponse.builder()
                .enabled(snapshot.isEnabled())
                .startAt(snapshot.getStartAt())
                .endAt(snapshot.getEndAt())
                .currentlyOpen(status == RegistrationWindowStatus.OPEN)
                .status(status)
                .serverTime(now)
                .updatedAt(snapshot.getUpdatedAt())
                .updatedBy(snapshot.getUpdatedBy())
                .build();
    }

    private String buildScheduledClosedMessage(Instant startAt) {
        return ErrorCode.REGISTRATION_SCHEDULED.getMessage().formatted(UTC_FORMATTER.format(startAt));
    }
}
