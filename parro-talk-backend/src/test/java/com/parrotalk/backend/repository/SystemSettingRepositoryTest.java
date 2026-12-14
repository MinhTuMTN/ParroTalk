package com.parrotalk.backend.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.SystemSettingKey;
import com.parrotalk.backend.constant.SystemSettingValueType;
import com.parrotalk.backend.entity.SystemSetting;
import com.parrotalk.backend.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SystemSettingRepositoryTest {

    @MockitoBean
    private ResendClient resendClient;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    @Autowired
    private SystemSettingRepository systemSettingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User createAdminUser(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        return userRepository.saveAndFlush(User.builder()
                .email(prefix + "-" + suffix + "@parrotalk.fun")
                .displayUsername(prefix + "_" + suffix)
                .fullName("Admin " + suffix)
                .password("$2a$10$hash")
                .role(Role.ADMIN)
                .enabled(true)
                .emailVerified(true)
                .build());
    }

    @Test
    void saveFindByKeysAndUpdatePersistsTimestampsAndValues() {
        User firstAdmin = createAdminUser("admin1");
        User secondAdmin = createAdminUser("admin2");

        SystemSetting enabled = SystemSetting.builder()
                .settingKey(SystemSettingKey.AUTH_REGISTRATION_ENABLED)
                .settingValue("false")
                .valueType(SystemSettingValueType.BOOLEAN)
                .description("Whether registration is enabled")
                .updatedBy(firstAdmin.getId())
                .build();
        SystemSetting startAt = SystemSetting.builder()
                .settingKey(SystemSettingKey.AUTH_REGISTRATION_START_AT)
                .settingValue("2026-12-14T10:00:00Z")
                .valueType(SystemSettingValueType.DATETIME)
                .description("Start timestamp")
                .updatedBy(firstAdmin.getId())
                .build();
        SystemSetting unrelated = SystemSetting.builder()
                .settingKey("feature.other.flag")
                .settingValue("123")
                .valueType(SystemSettingValueType.NUMBER)
                .build();

        List<SystemSetting> saved = systemSettingRepository.saveAll(List.of(enabled, startAt, unrelated));
        systemSettingRepository.flush();

        SystemSetting persistedEnabled = saved.get(0);
        assertThat(persistedEnabled.getCreatedAt()).isNotNull();
        assertThat(persistedEnabled.getUpdatedAt()).isNotNull();
        Instant initialUpdatedAt = persistedEnabled.getUpdatedAt();

        entityManager.clear();

        List<SystemSetting> loaded = systemSettingRepository.findBySettingKeyIn(SystemSettingKey.AUTH_REGISTRATION_KEYS);
        assertThat(loaded)
                .extracting(SystemSetting::getSettingKey)
                .containsExactlyInAnyOrder(
                        SystemSettingKey.AUTH_REGISTRATION_ENABLED,
                        SystemSettingKey.AUTH_REGISTRATION_START_AT);

        SystemSetting toUpdate = loaded.stream()
                .filter(s -> SystemSettingKey.AUTH_REGISTRATION_ENABLED.equals(s.getSettingKey()))
                .findFirst()
                .orElseThrow();
        Instant explicitUpdateTime = initialUpdatedAt.plusSeconds(5).truncatedTo(ChronoUnit.MICROS);
        toUpdate.setSettingValue("true");
        toUpdate.setUpdatedBy(secondAdmin.getId());
        toUpdate.setUpdatedAt(explicitUpdateTime);
        systemSettingRepository.saveAndFlush(toUpdate);

        entityManager.clear();

        SystemSetting reloaded = systemSettingRepository
                .findById(SystemSettingKey.AUTH_REGISTRATION_ENABLED)
                .orElseThrow();
        assertThat(reloaded.getSettingValue()).isEqualTo("true");
        assertThat(reloaded.getUpdatedBy()).isEqualTo(secondAdmin.getId());
        assertThat(reloaded.getUpdatedAt()).isAfter(initialUpdatedAt);
        assertThat(reloaded.getUpdatedAt()).isEqualTo(explicitUpdateTime);
    }
}
