package com.parrotalk.backend.service.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.RegistrationWindowStatus;
import com.parrotalk.backend.constant.SystemSettingKey;
import com.parrotalk.backend.constant.SystemSettingValueType;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsResponse;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsSnapshot;
import com.parrotalk.backend.dto.admin.settings.UpdateRegistrationSettingsRequest;
import com.parrotalk.backend.entity.SystemSetting;
import com.parrotalk.backend.exception.AuthException;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.SystemSettingRepository;
import com.parrotalk.backend.security.RegistrationDisabledOAuth2Exception;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class RegistrationSettingsServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-14T12:00:00Z");

    private Clock clock;
    private SystemSettingCacheService cacheService;
    private RegistrationSettingsService service;

    private SystemSettingRepository systemSettingRepository;
    private SystemSettingCacheService realCacheService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        cacheService = mock(SystemSettingCacheService.class);
        service = new RegistrationSettingsService(cacheService, clock);

        systemSettingRepository = mock(SystemSettingRepository.class);
        realCacheService = new SystemSettingCacheService(systemSettingRepository, clock);
    }

    @Test
    void evaluateStatusReturnsDisabledWhenEnabledIsFalseEvenInsideWindow() {
        RegistrationSettingsSnapshot snapshot = RegistrationSettingsSnapshot.builder()
                .enabled(false)
                .startAt(FIXED_NOW.minusSeconds(3600))
                .endAt(FIXED_NOW.plusSeconds(3600))
                .build();

        assertEquals(RegistrationWindowStatus.DISABLED, service.evaluateStatus(snapshot, FIXED_NOW));
    }

    @Test
    void evaluateStatusReturnsOpenWhenEnabledAndBothBoundsAreNull() {
        RegistrationSettingsSnapshot snapshot = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .build();

        assertEquals(RegistrationWindowStatus.OPEN, service.evaluateStatus(snapshot, FIXED_NOW));
    }

    @Test
    void evaluateStatusHandlesStartOnlyBoundsInclusively() {
        RegistrationSettingsSnapshot atStart = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(FIXED_NOW)
                .build();
        assertEquals(RegistrationWindowStatus.OPEN, service.evaluateStatus(atStart, FIXED_NOW));
        assertEquals(RegistrationWindowStatus.OPEN, service.evaluateStatus(atStart, FIXED_NOW.plusSeconds(60)));
    }

    @Test
    void evaluateStatusHandlesEndOnlyBoundsInclusively() {
        RegistrationSettingsSnapshot atEnd = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .endAt(FIXED_NOW)
                .build();
        assertEquals(RegistrationWindowStatus.OPEN, service.evaluateStatus(atEnd, FIXED_NOW));
        assertEquals(RegistrationWindowStatus.OPEN, service.evaluateStatus(atEnd, FIXED_NOW.minusSeconds(60)));
    }

    @Test
    void evaluateStatusReturnsScheduledBeforeStartAtAndIncludesOpensAtMessage() {
        Instant opensAt = Instant.parse("2026-12-20T09:30:00Z");
        RegistrationSettingsSnapshot snapshot = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(opensAt)
                .endAt(opensAt.plusSeconds(7200))
                .build();
        when(cacheService.getRegistrationSettingsSnapshot()).thenReturn(snapshot);

        RegistrationSettingsResponse response = service.getRegistrationSettings();
        assertEquals(RegistrationWindowStatus.SCHEDULED, response.getStatus());
        assertFalse(response.isCurrentlyOpen());

        AuthException authEx = assertThrows(AuthException.class, () -> service.assertRegistrationOpen());
        assertEquals(ErrorCode.REGISTRATION_DISABLED, authEx.getErrorCode());
        assertTrue(authEx.getMessage().contains("2026-12-20 09:30 UTC"));

        RegistrationDisabledOAuth2Exception oauthEx = assertThrows(
                RegistrationDisabledOAuth2Exception.class,
                () -> service.assertRegistrationOpenForOAuth());
        assertEquals(RegistrationDisabledOAuth2Exception.ERROR_CODE, oauthEx.getError().getErrorCode());
        assertEquals(opensAt, oauthEx.getOpensAt());
        assertTrue(oauthEx.getMessage().contains("2026-12-20 09:30 UTC"));
    }

    @Test
    void evaluateStatusReturnsExpiredAfterEndAtAndBlocksBothAuthFlows() {
        Instant endedAt = FIXED_NOW.minusSeconds(1);
        RegistrationSettingsSnapshot snapshot = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(FIXED_NOW.minusSeconds(3600))
                .endAt(endedAt)
                .build();
        when(cacheService.getRegistrationSettingsSnapshot()).thenReturn(snapshot);

        RegistrationSettingsResponse response = service.getRegistrationSettings();
        assertEquals(RegistrationWindowStatus.EXPIRED, response.getStatus());
        assertFalse(response.isCurrentlyOpen());

        AuthException authEx = assertThrows(AuthException.class, () -> service.assertRegistrationOpen());
        assertEquals(ErrorCode.REGISTRATION_DISABLED, authEx.getErrorCode());
        assertEquals(ErrorCode.REGISTRATION_DISABLED.getMessage(), authEx.getMessage());

        RegistrationDisabledOAuth2Exception oauthEx = assertThrows(
                RegistrationDisabledOAuth2Exception.class,
                () -> service.assertRegistrationOpenForOAuth());
        assertNull(oauthEx.getOpensAt());
    }

    @Test
    void assertRegistrationOpenSucceedsWhenWindowIsOpen() {
        RegistrationSettingsSnapshot snapshot = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(FIXED_NOW.minusSeconds(60))
                .endAt(FIXED_NOW.plusSeconds(60))
                .build();
        when(cacheService.getRegistrationSettingsSnapshot()).thenReturn(snapshot);

        service.assertRegistrationOpen();
        service.assertRegistrationOpenForOAuth();
    }

    @Test
    void updateRegistrationSettingsRejectsEqualOrInvertedWindowWithoutSavingOrEvicting() {
        UUID adminId = UUID.randomUUID();
        UpdateRegistrationSettingsRequest equalBounds = UpdateRegistrationSettingsRequest.builder()
                .enabled(true)
                .startAt(FIXED_NOW)
                .endAt(FIXED_NOW)
                .build();

        ParroTalkException equalEx = assertThrows(
                ParroTalkException.class,
                () -> service.updateRegistrationSettings(equalBounds, adminId));
        assertEquals(ErrorCode.INVALID_REGISTRATION_WINDOW.name(), equalEx.getErrorCode());

        UpdateRegistrationSettingsRequest invertedBounds = UpdateRegistrationSettingsRequest.builder()
                .enabled(true)
                .startAt(FIXED_NOW.plusSeconds(600))
                .endAt(FIXED_NOW)
                .build();

        ParroTalkException invertedEx = assertThrows(
                ParroTalkException.class,
                () -> service.updateRegistrationSettings(invertedBounds, adminId));
        assertEquals(ErrorCode.INVALID_REGISTRATION_WINDOW.name(), invertedEx.getErrorCode());

        verify(cacheService, never()).saveRegistrationSettings(anyBoolean(), any(), any(), any());
        verify(cacheService, never()).evictRegistrationSettingsCache();
    }

    @Test
    void updateRegistrationSettingsSavesDbFirstThenEvictsCache() {
        UUID adminId = UUID.randomUUID();
        Instant startAt = FIXED_NOW.minusSeconds(60);
        Instant endAt = FIXED_NOW.plusSeconds(3600);
        RegistrationSettingsSnapshot savedSnapshot = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(startAt)
                .endAt(endAt)
                .updatedAt(FIXED_NOW)
                .updatedBy(adminId)
                .build();

        when(cacheService.saveRegistrationSettings(true, startAt, endAt, adminId)).thenReturn(savedSnapshot);

        RegistrationSettingsResponse response = service.updateRegistrationSettings(
                UpdateRegistrationSettingsRequest.builder()
                        .enabled(true)
                        .startAt(startAt)
                        .endAt(endAt)
                        .build(),
                adminId);

        assertTrue(response.isEnabled());
        assertTrue(response.isCurrentlyOpen());
        assertEquals(RegistrationWindowStatus.OPEN, response.getStatus());
        assertEquals(FIXED_NOW, response.getServerTime());
        assertEquals(adminId, response.getUpdatedBy());

        InOrder order = inOrder(cacheService);
        order.verify(cacheService).saveRegistrationSettings(true, startAt, endAt, adminId);
        order.verify(cacheService).evictRegistrationSettingsCache();
    }

    @Test
    void updateRegistrationSettingsRetriesTransientEvictFailureAndSucceeds() {
        UUID adminId = UUID.randomUUID();
        RegistrationSettingsSnapshot savedSnapshot = RegistrationSettingsSnapshot.builder()
                .enabled(false)
                .updatedAt(FIXED_NOW)
                .updatedBy(adminId)
                .build();

        when(cacheService.saveRegistrationSettings(false, null, null, adminId)).thenReturn(savedSnapshot);
        doThrow(new RuntimeException("Transient Redis timeout"))
                .doNothing()
                .when(cacheService).evictRegistrationSettingsCache();

        RegistrationSettingsResponse response = service.updateRegistrationSettings(
                UpdateRegistrationSettingsRequest.builder().enabled(false).build(),
                adminId);

        assertFalse(response.isEnabled());
        assertEquals(RegistrationWindowStatus.DISABLED, response.getStatus());
        verify(cacheService, times(2)).evictRegistrationSettingsCache();
    }

    @Test
    void updateRegistrationSettingsThrowsWhenCacheEvictionFailsPersistently() {
        UUID adminId = UUID.randomUUID();
        RegistrationSettingsSnapshot savedSnapshot = RegistrationSettingsSnapshot.builder()
                .enabled(false)
                .updatedAt(FIXED_NOW)
                .updatedBy(adminId)
                .build();

        when(cacheService.saveRegistrationSettings(false, null, null, adminId)).thenReturn(savedSnapshot);
        doThrow(new RuntimeException("Redis down"))
                .when(cacheService).evictRegistrationSettingsCache();

        ParroTalkException ex = assertThrows(
                ParroTalkException.class,
                () -> service.updateRegistrationSettings(
                        UpdateRegistrationSettingsRequest.builder().enabled(false).build(),
                        adminId));

        assertEquals(ErrorCode.SYSTEM_SETTINGS_CACHE_EVICT_FAILED.name(), ex.getErrorCode());
        verify(cacheService, times(3)).evictRegistrationSettingsCache();
    }

    @Test
    void cacheServiceDefaultsToDisabledWhenNoRowsExist() {
        when(systemSettingRepository.findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS))
                .thenReturn(List.of());

        RegistrationSettingsSnapshot snapshot = realCacheService.getRegistrationSettingsSnapshot();

        assertFalse(snapshot.isEnabled());
        assertNull(snapshot.getStartAt());
        assertNull(snapshot.getEndAt());
    }

    @Test
    void cacheServiceFailsClosedOnMalformedTimestamp() {
        UUID updater = UUID.randomUUID();

        when(systemSettingRepository.findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS))
                .thenReturn(List.of(
                        SystemSetting.builder()
                                .settingKey(SystemSettingKey.AUTH_REGISTRATION_ENABLED)
                                .settingValue("true")
                                .valueType(SystemSettingValueType.BOOLEAN)
                                .updatedAt(FIXED_NOW)
                                .updatedBy(updater)
                                .build(),
                        SystemSetting.builder()
                                .settingKey(SystemSettingKey.AUTH_REGISTRATION_START_AT)
                                .settingValue("2026-12-14T10:00:00Z")
                                .valueType(SystemSettingValueType.DATETIME)
                                .updatedAt(FIXED_NOW)
                                .updatedBy(updater)
                                .build(),
                        SystemSetting.builder()
                                .settingKey(SystemSettingKey.AUTH_REGISTRATION_END_AT)
                                .settingValue("not-a-timestamp")
                                .valueType(SystemSettingValueType.DATETIME)
                                .updatedAt(FIXED_NOW)
                                .updatedBy(updater)
                                .build()
                ));

        RegistrationSettingsSnapshot snapshot = realCacheService.getRegistrationSettingsSnapshot();

        assertFalse(snapshot.isEnabled());
        assertEquals(Instant.parse("2026-12-14T10:00:00Z"), snapshot.getStartAt());
        assertNull(snapshot.getEndAt());
        assertEquals(FIXED_NOW, snapshot.getUpdatedAt());
        assertEquals(updater, snapshot.getUpdatedBy());
    }

    @Test
    @SuppressWarnings("unchecked")
    void cacheServiceUpsertsMissingAndExistingSettingsRows() {
        UUID adminId = UUID.randomUUID();
        Instant startAt = Instant.parse("2026-12-15T00:00:00Z");

        SystemSetting existingEnabled = SystemSetting.builder()
                .settingKey(SystemSettingKey.AUTH_REGISTRATION_ENABLED)
                .settingValue("false")
                .valueType(SystemSettingValueType.BOOLEAN)
                .description("Custom desc")
                .build();

        when(systemSettingRepository.findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS))
                .thenReturn(List.of(existingEnabled));
        when(systemSettingRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        RegistrationSettingsSnapshot snapshot = realCacheService.saveRegistrationSettings(true, startAt, null, adminId);

        assertTrue(snapshot.isEnabled());
        assertEquals(startAt, snapshot.getStartAt());
        assertNull(snapshot.getEndAt());
        assertEquals(FIXED_NOW, snapshot.getUpdatedAt());
        assertEquals(adminId, snapshot.getUpdatedBy());

        ArgumentCaptor<List<SystemSetting>> captor = ArgumentCaptor.forClass(List.class);
        verify(systemSettingRepository).saveAll(captor.capture());
        verify(systemSettingRepository).flush();

        List<SystemSetting> saved = captor.getValue();
        assertEquals(3, saved.size());
        SystemSetting savedStart = saved.stream()
                .filter(s -> SystemSettingKey.AUTH_REGISTRATION_START_AT.equals(s.getSettingKey()))
                .findFirst()
                .orElse(null);
        assertNotNull(savedStart);
        assertEquals(startAt.toString(), savedStart.getSettingValue());
        assertEquals(SystemSettingValueType.DATETIME, savedStart.getValueType());
        assertEquals(FIXED_NOW, savedStart.getUpdatedAt());
    }
}
