package com.parrotalk.backend.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

class CacheConfigSystemSettingsSerializationTest {

    @Test
    void systemSettingsCacheUsesZeroTtl() {
        assertEquals(Duration.ZERO, CacheConfig.cacheTtls().get(CacheNames.SYSTEM_SETTINGS_CACHE));
    }

    @Test
    void registrationSettingsSnapshotRoundTripsWithProductionSerializer() {
        CacheConfig cacheConfig = new CacheConfig();
        GenericJackson2JsonRedisSerializer serializer =
                CacheConfig.buildRedisSerializer(cacheConfig.objectMapper());

        RegistrationSettingsSnapshot populated = RegistrationSettingsSnapshot.builder()
                .enabled(true)
                .startAt(Instant.parse("2026-12-14T10:00:00Z"))
                .endAt(Instant.parse("2026-12-20T10:00:00Z"))
                .updatedAt(Instant.parse("2026-12-14T09:00:00Z"))
                .updatedBy(UUID.randomUUID())
                .build();

        Object deserializedPopulated = serializer.deserialize(serializer.serialize(populated));
        assertNotNull(deserializedPopulated);
        RegistrationSettingsSnapshot restoredPopulated = (RegistrationSettingsSnapshot) deserializedPopulated;
        assertEquals(populated, restoredPopulated);

        RegistrationSettingsSnapshot withNulls = RegistrationSettingsSnapshot.builder()
                .enabled(false)
                .startAt(null)
                .endAt(null)
                .updatedAt(null)
                .updatedBy(null)
                .build();

        Object deserializedNulls = serializer.deserialize(serializer.serialize(withNulls));
        assertNotNull(deserializedNulls);
        RegistrationSettingsSnapshot restoredNulls = (RegistrationSettingsSnapshot) deserializedNulls;
        assertEquals(withNulls, restoredNulls);
        assertNull(restoredNulls.getStartAt());
        assertNull(restoredNulls.getEndAt());
    }

    @Test
    void errorHandlerRethrowsEvictAndClearErrorsOnlyForPermanentSystemSettingsCache() {
        CacheErrorHandler errorHandler = new CacheConfig().errorHandler();
        assertNotNull(errorHandler);

        Cache permanentCache = mock(Cache.class);
        when(permanentCache.getName()).thenReturn(CacheNames.SYSTEM_SETTINGS_CACHE);

        Cache standardCache = mock(Cache.class);
        when(standardCache.getName()).thenReturn(CacheNames.USER_CACHE);

        RuntimeException redisDown = new RuntimeException("Redis unreachable");

        RuntimeException evictThrown = assertThrows(
                RuntimeException.class,
                () -> errorHandler.handleCacheEvictError(redisDown, permanentCache, "auth.registration"));
        assertSame(redisDown, evictThrown);

        RuntimeException clearThrown = assertThrows(
                RuntimeException.class,
                () -> errorHandler.handleCacheClearError(redisDown, permanentCache));
        assertSame(redisDown, clearThrown);

        assertDoesNotThrow(() -> errorHandler.handleCacheEvictError(redisDown, standardCache, "user-1"));
        assertDoesNotThrow(() -> errorHandler.handleCacheClearError(redisDown, standardCache));
        assertDoesNotThrow(() -> errorHandler.handleCacheGetError(redisDown, permanentCache, "auth.registration"));
        verify(permanentCache).evict("auth.registration");
        assertDoesNotThrow(() -> errorHandler.handleCachePutError(redisDown, permanentCache, "auth.registration", "val"));
    }
}
