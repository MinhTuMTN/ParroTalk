package com.parrotalk.backend.controller.admin;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.SystemSettingKey;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.repository.SystemSettingRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.security.JwtUtils;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "spring.cache.type=none")
@ActiveProfiles("test")
@Import(AdminSystemSettingsControllerSecurityTest.CacheTestConfig.class)
class AdminSystemSettingsControllerSecurityTest {

    @TestConfiguration
    static class CacheTestConfig {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }

    private static final String ENDPOINT = "/api/admin/settings/registration";

    @MockitoBean
    private ResendClient resendClient;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SystemSettingRepository systemSettingRepository;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtils jwtUtils;

    private MockMvc mockMvc;
    private User adminUser;
    private User regularUser;
    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        cleanSettingsAndCache();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        adminUser = saveUser(Role.ADMIN);
        regularUser = saveUser(Role.USER);
        adminToken = jwtUtils.generateToken(adminUser);
        userToken = jwtUtils.generateToken(regularUser);
    }

    @AfterEach
    void tearDown() {
        cleanSettingsAndCache();
        if (adminUser != null) {
            userRepository.deleteById(adminUser.getId());
        }
        if (regularUser != null) {
            userRepository.deleteById(regularUser.getId());
        }
    }

    private void cleanSettingsAndCache() {
        systemSettingRepository.deleteAllByIdInBatch(SystemSettingKey.AUTH_REGISTRATION_KEYS);
        Cache cache = cacheManager.getCache(CacheNames.SYSTEM_SETTINGS_CACHE);
        if (cache != null) {
            cache.clear();
        }
    }

    private User saveUser(Role role) {
        return userRepository.save(User.builder()
                .email(role + "-" + UUID.randomUUID().toString().substring(0, 6) + "@parrotalk.fun")
                .fullName(role.name())
                .password(passwordEncoder.encode("Passw0rd!123"))
                .role(role)
                .enabled(true)
                .emailVerified(true)
                .build());
    }

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mockMvc.perform(get(ENDPOINT))
                .andExpect(result -> assertTrue(
                        result.getResponse().getStatus() == 401 || result.getResponse().getStatus() == 403));

        mockMvc.perform(put(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(result -> assertTrue(
                        result.getResponse().getStatus() == 401 || result.getResponse().getStatus() == 403));
    }

    @Test
    void nonAdminUserIsForbidden() throws Exception {
        mockMvc.perform(get(ENDPOINT).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(put(ENDPOINT)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminValidationRejectsMissingEnabledMalformedJsonAndInvertedWindow() throws Exception {
        mockMvc.perform(put(ENDPOINT)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(put(ENDPOINT)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"startAt\":\"not-an-iso-timestamp\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String body = """
                {
                  "enabled": true,
                  "startAt": "%s",
                  "endAt": "%s"
                }
                """.formatted(now.plus(1, ChronoUnit.DAYS), now);

        mockMvc.perform(put(ENDPOINT)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_REGISTRATION_WINDOW"));
    }

    @Test
    void adminCanReadAndUpdateRegistrationSettingsEndToEnd() throws Exception {
        mockMvc.perform(get(ENDPOINT).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.enabled").value(false))
                .andExpect(jsonPath("$.result.currentlyOpen").value(false))
                .andExpect(jsonPath("$.result.status").value("DISABLED"));

        Instant startAt = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Instant endAt = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        String updateBody = """
                {
                  "enabled": true,
                  "startAt": "%s",
                  "endAt": "%s"
                }
                """.formatted(startAt, endAt);

        mockMvc.perform(put(ENDPOINT)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.enabled").value(true))
                .andExpect(jsonPath("$.result.currentlyOpen").value(true))
                .andExpect(jsonPath("$.result.status").value("OPEN"))
                .andExpect(jsonPath("$.result.startAt").value(startAt.toString()))
                .andExpect(jsonPath("$.result.endAt").value(endAt.toString()))
                .andExpect(jsonPath("$.result.updatedBy").value(adminUser.getId().toString()));

        mockMvc.perform(get(ENDPOINT).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.enabled").value(true))
                .andExpect(jsonPath("$.result.status").value("OPEN"))
                .andExpect(jsonPath("$.result.updatedBy").value(adminUser.getId().toString()));
    }
}
