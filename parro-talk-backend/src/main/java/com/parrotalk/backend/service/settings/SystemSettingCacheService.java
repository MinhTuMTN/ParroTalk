package com.parrotalk.backend.service.settings;

import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.SystemSettingKey;
import com.parrotalk.backend.constant.SystemSettingValueType;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsSnapshot;
import com.parrotalk.backend.entity.SystemSetting;
import com.parrotalk.backend.repository.SystemSettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dedicated Spring bean managing DB persistence and permanent Redis caching for system settings.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SystemSettingCacheService {

    public static final String REGISTRATION_CACHE_KEY = "auth.registration";

    private static final String DESC_REGISTRATION_ENABLED = "Whether new user registration is enabled";
    private static final String DESC_REGISTRATION_START_AT = "UTC ISO-8601 timestamp when registration opens (nullable = no start bound)";
    private static final String DESC_REGISTRATION_END_AT = "UTC ISO-8601 timestamp when registration closes (nullable = no end bound)";

    private final SystemSettingRepository systemSettingRepository;
    private final Clock clock;

    /**
     * Loads the raw registration settings snapshot from Redis cache or falls back to the database.
     *
     * @return non-null {@link RegistrationSettingsSnapshot}
     */
    @Cacheable(cacheNames = CacheNames.SYSTEM_SETTINGS_CACHE, key = "'" + REGISTRATION_CACHE_KEY + "'")
    @Transactional(readOnly = true)
    public RegistrationSettingsSnapshot getRegistrationSettingsSnapshot() {
        List<SystemSetting> settings = systemSettingRepository.findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS);
        return toSnapshot(settings);
    }

    /**
     * Upserts the registration settings in PostgreSQL within a write transaction.
     *
     * @param enabled whether registration is enabled
     * @param startAt optional UTC start time
     * @param endAt optional UTC end time
     * @param updatedBy admin user id performing the change
     * @return updated snapshot reflecting saved DB values
     */
    @Transactional
    public RegistrationSettingsSnapshot saveRegistrationSettings(
            boolean enabled,
            @Nullable Instant startAt,
            @Nullable Instant endAt,
            @Nullable UUID updatedBy) {
        Map<String, SystemSetting> existingByKey = systemSettingRepository
                .findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS)
                .stream()
                .collect(Collectors.toMap(SystemSetting::getSettingKey, Function.identity()));

        Instant now = clock.instant();

        SystemSetting enabledSetting = upsertSetting(
                existingByKey,
                SystemSettingKey.AUTH_REGISTRATION_ENABLED,
                String.valueOf(enabled),
                SystemSettingValueType.BOOLEAN,
                DESC_REGISTRATION_ENABLED,
                updatedBy,
                now);

        SystemSetting startSetting = upsertSetting(
                existingByKey,
                SystemSettingKey.AUTH_REGISTRATION_START_AT,
                startAt != null ? startAt.toString() : null,
                SystemSettingValueType.DATETIME,
                DESC_REGISTRATION_START_AT,
                updatedBy,
                now);

        SystemSetting endSetting = upsertSetting(
                existingByKey,
                SystemSettingKey.AUTH_REGISTRATION_END_AT,
                endAt != null ? endAt.toString() : null,
                SystemSettingValueType.DATETIME,
                DESC_REGISTRATION_END_AT,
                updatedBy,
                now);

        List<SystemSetting> saved = systemSettingRepository.saveAll(List.of(enabledSetting, startSetting, endSetting));
        systemSettingRepository.flush();
        return toSnapshot(saved);
    }

    /**
     * Evicts the permanently cached registration settings entry so the next reader reloads committed DB state.
     */
    @CacheEvict(cacheNames = CacheNames.SYSTEM_SETTINGS_CACHE, key = "'" + REGISTRATION_CACHE_KEY + "'")
    public void evictRegistrationSettingsCache() {
        log.info("Evicted permanent Redis cache entry for key '{}'", REGISTRATION_CACHE_KEY);
    }

    private SystemSetting upsertSetting(
            Map<String, SystemSetting> existingByKey,
            String key,
            @Nullable String value,
            SystemSettingValueType valueType,
            String description,
            @Nullable UUID updatedBy,
            Instant now) {
        SystemSetting setting = existingByKey.get(key);
        if (setting == null) {
            return SystemSetting.builder()
                    .settingKey(key)
                    .settingValue(value)
                    .valueType(valueType)
                    .description(description)
                    .updatedBy(updatedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
        }
        setting.setSettingValue(value);
        setting.setValueType(valueType);
        if (setting.getDescription() == null) {
            setting.setDescription(description);
        }
        setting.setUpdatedBy(updatedBy);
        setting.setUpdatedAt(now);
        return setting;
    }

    private RegistrationSettingsSnapshot toSnapshot(List<SystemSetting> settings) {
        Map<String, SystemSetting> byKey = settings.stream()
                .collect(Collectors.toMap(SystemSetting::getSettingKey, Function.identity(), (first, second) -> second));

        boolean enabled = parseBooleanOrFalse(byKey.get(SystemSettingKey.AUTH_REGISTRATION_ENABLED));

        boolean hasMalformedTimestamp = false;
        Instant startAt = null;
        SystemSetting startSetting = byKey.get(SystemSettingKey.AUTH_REGISTRATION_START_AT);
        if (hasNonBlankValue(startSetting)) {
            startAt = parseInstantOrNull(startSetting);
            if (startAt == null) {
                hasMalformedTimestamp = true;
            }
        }

        Instant endAt = null;
        SystemSetting endSetting = byKey.get(SystemSettingKey.AUTH_REGISTRATION_END_AT);
        if (hasNonBlankValue(endSetting)) {
            endAt = parseInstantOrNull(endSetting);
            if (endAt == null) {
                hasMalformedTimestamp = true;
            }
        }

        if (hasMalformedTimestamp) {
            log.error("Detected malformed registration window timestamp in system_settings. Failing closed (enabled=false).");
            enabled = false;
        }

        Instant latestUpdatedAt = null;
        UUID latestUpdatedBy = null;
        for (SystemSetting setting : settings) {
            Instant candidate = setting.getUpdatedAt();
            if (candidate != null && (latestUpdatedAt == null || candidate.isAfter(latestUpdatedAt))) {
                latestUpdatedAt = candidate;
                latestUpdatedBy = setting.getUpdatedBy();
            }
        }

        return RegistrationSettingsSnapshot.builder()
                .enabled(enabled)
                .startAt(startAt)
                .endAt(endAt)
                .updatedAt(latestUpdatedAt)
                .updatedBy(latestUpdatedBy)
                .build();
    }

    private boolean parseBooleanOrFalse(@Nullable SystemSetting setting) {
        if (setting == null || setting.getSettingValue() == null) {
            return false;
        }
        return Boolean.parseBoolean(setting.getSettingValue().trim());
    }

    private boolean hasNonBlankValue(@Nullable SystemSetting setting) {
        return setting != null && setting.getSettingValue() != null && !setting.getSettingValue().isBlank();
    }

    @Nullable
    private Instant parseInstantOrNull(SystemSetting setting) {
        String rawValue = setting.getSettingValue();
        if (rawValue == null) {
            return null;
        }
        try {
            return Instant.parse(rawValue.trim());
        } catch (DateTimeParseException e) {
            log.error("Invalid ISO-8601 timestamp '{}' for setting '{}'.", rawValue, setting.getSettingKey());
            return null;
        }
    }
}
