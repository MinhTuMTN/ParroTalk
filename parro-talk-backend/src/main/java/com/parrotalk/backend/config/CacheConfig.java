package com.parrotalk.backend.config;

import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.security.jackson2.CoreJackson2Module;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.parrotalk.backend.constant.CacheNames;
import lombok.extern.slf4j.Slf4j;

/**
 * Redis cache config.
 * 
 * @author MinhTuMTN
 */
@Slf4j
@Configuration
public class CacheConfig implements CachingConfigurer {

    private static final Map<String, Duration> CACHE_TTLS = Map.ofEntries(
            Map.entry(CacheNames.LESSON_SEARCH_CACHE, Duration.ofMinutes(5)),
            Map.entry(CacheNames.LESSON_DETAIL_CACHE, Duration.ofHours(1)),
            Map.entry(CacheNames.FEATURED_LESSONS_CACHE, Duration.ofMinutes(30)),
            Map.entry(CacheNames.USER_CACHE, Duration.ofHours(2)),
            Map.entry(CacheNames.ADMIN_USER_DETAIL_CACHE, Duration.ofMinutes(15)),
            Map.entry(CacheNames.LIBRARY_SECTIONS_CACHE, Duration.ofMinutes(5)),
            Map.entry(CacheNames.SEMANTIC_QUERY_EMBEDDING_CACHE, Duration.ofMinutes(5)),
            Map.entry(CacheNames.READING_PUBLIC_TESTS_CACHE, Duration.ofMinutes(15)),
            Map.entry(CacheNames.READING_MY_TESTS_CACHE, Duration.ofMinutes(15)),
            Map.entry(CacheNames.READING_CATEGORIES_CACHE, Duration.ofMinutes(15)),
            Map.entry(CacheNames.SYSTEM_SETTINGS_CACHE, Duration.ZERO));

    static Map<String, Duration> cacheTtls() {
        return CACHE_TTLS;
    }

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    static GenericJackson2JsonRedisSerializer buildRedisSerializer(ObjectMapper baseMapper) {
        ObjectMapper redisMapper = baseMapper.copy();
        redisMapper.registerModule(new CoreJackson2Module());
        redisMapper.activateDefaultTyping(
                BasicPolymorphicTypeValidator.builder()
                        .allowIfBaseType(Object.class)
                        .build(),
                ObjectMapper.DefaultTyping.EVERYTHING,
                JsonTypeInfo.As.PROPERTY);

        return new GenericJackson2JsonRedisSerializer(redisMapper);
    }

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis", matchIfMissing = true)
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory, ObjectMapper baseMapper) {
        GenericJackson2JsonRedisSerializer serializer = buildRedisSerializer(baseMapper);

        RedisCacheConfiguration defaultConfig =
                RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofMinutes(30))
                        .serializeKeysWith(
                                RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                        .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer))
                        .disableCachingNullValues();

        Map<String, RedisCacheConfiguration> cacheConfigs = CACHE_TTLS.entrySet().stream()
                .collect(Collectors.toMap(entry -> entry.getKey(), entry -> defaultConfig.entryTtl(entry.getValue())));

        return RedisCacheManager.builder(connectionFactory).cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigs).build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new SimpleCacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Failed to get value from cache '{}' with key '{}'. Evicting key and falling back to database. Error: {}",
                        cache.getName(), key, exception.getMessage());
                try {
                    cache.evict(key);
                } catch (Exception e) {
                    log.error("Failed to evict corrupted cache key '{}'", key, e);
                }
            }

            @Override
            public void handleCachePutError(RuntimeException exception, Cache cache, Object key, @Nullable Object value) {
                log.warn("Failed to put value into cache '{}' with key '{}'. Continuing without cache. Error: {}",
                        cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                if (CacheNames.SYSTEM_SETTINGS_CACHE.equals(cache.getName())) {
                    log.error("Critical: failed to evict key '{}' from permanent cache '{}'. Error: {}",
                            key, cache.getName(), exception.getMessage(), exception);
                    throw exception;
                }
                log.warn("Failed to evict key '{}' from cache '{}'. Error: {}",
                        key, cache.getName(), exception.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, Cache cache) {
                if (CacheNames.SYSTEM_SETTINGS_CACHE.equals(cache.getName())) {
                    log.error("Critical: failed to clear permanent cache '{}'. Error: {}",
                            cache.getName(), exception.getMessage(), exception);
                    throw exception;
                }
                log.warn("Failed to clear cache '{}'. Error: {}",
                        cache.getName(), exception.getMessage());
            }
        };
    }
}
