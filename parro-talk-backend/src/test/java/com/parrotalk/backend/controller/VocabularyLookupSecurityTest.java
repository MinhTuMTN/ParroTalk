package com.parrotalk.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parrotalk.backend.ParroTalkBackendApplication;
import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.security.JwtUtils;
import com.parrotalk.backend.service.VocabularyLookupService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(classes = ParroTalkBackendApplication.class)
@ActiveProfiles("test")
class VocabularyLookupSecurityTest {

    @MockitoBean
    private ResendClient resendClient;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    @MockitoBean
    private VocabularyLookupService lookupService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtUtils jwtUtils;

    @Value("${application.security.jwt.secret-key}")
    private String jwtSecretKey;

    private MockMvc mockMvc;
    private User savedUser;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        savedUser = userRepository.save(User.builder()
                .email("lookup-sec-" + UUID.randomUUID() + "@parrotalk.fun")
                .fullName("Lookup Security User")
                .role(Role.USER)
                .enabled(true)
                .emailVerified(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (savedUser != null && savedUser.getId() != null) {
            userRepository.deleteById(savedUser.getId());
        }
    }

    @Test
    @DisplayName("All /api/vocabulary/lookup endpoints reject anonymous requests with 401")
    void lookupEndpoints_AnonymousRequests_Return401() throws Exception {
        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "story"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "story"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/vocabulary/lookup/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(lookupService);
    }

    @Test
    @DisplayName("GET /api/vocabulary/lookup and /stream reject malformed or expired Bearer tokens with 401")
    void lookupEndpoints_MalformedOrExpiredJwt_Return401() throws Exception {
        String malformedHeader = "Bearer invalid.jwt.token";
        String expiredToken = Jwts.builder()
                .setSubject(savedUser.getEmail())
                .setIssuedAt(new Date(System.currentTimeMillis() - 120_000))
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(Keys.hmacShaKeyFor(jwtSecretKey.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();
        String expiredHeader = "Bearer " + expiredToken;

        mockMvc.perform(get("/api/vocabulary/lookup")
                        .param("word", "story")
                        .header("Authorization", malformedHeader))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/vocabulary/lookup/stream")
                        .param("word", "story")
                        .header("Authorization", malformedHeader))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/vocabulary/lookup")
                        .param("word", "story")
                        .header("Authorization", expiredHeader))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/vocabulary/lookup/stream")
                        .param("word", "story")
                        .header("Authorization", expiredHeader))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(lookupService);
    }

    @Test
    @DisplayName("Authenticated user can call GET /api/vocabulary/lookup and /stream including async SSE dispatch")
    void lookupEndpoints_AuthenticatedUser_Return200() throws Exception {
        String token = jwtUtils.generateToken(savedUser);
        VocabularyLookupResponse response = new VocabularyLookupResponse(
                UUID.randomUUID(), "story", "story", null, "câu chuyện", "IMPORT_JSON", true,
                "groq:openai/gpt-oss-120b", null, List.of("stories"), List.of(), List.of(), List.of(), List.of(), List.of(), null);

        when(lookupService.lookup(eq("story"), isNull(), any(User.class))).thenReturn(response);
        when(lookupService.lookup(eq("story"), isNull(), any(User.class), any())).thenReturn(response);

        mockMvc.perform(get("/api/vocabulary/lookup")
                        .param("word", "story")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.word").value("story"));

        MvcResult asyncResult = mockMvc.perform(get("/api/vocabulary/lookup/stream")
                        .param("word", "story")
                        .header("Authorization", "Bearer " + token))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body).contains("event:result");
        assertThat(body).contains("\"word\":\"story\"");
    }

    @Test
    @DisplayName("Authenticated user with invalid word parameter is rejected at controller boundary with 400 VALIDATION_ERROR")
    void lookupEndpoints_InvalidWordParam_RejectedAtControllerBoundary() throws Exception {
        String token = jwtUtils.generateToken(savedUser);

        mockMvc.perform(get("/api/vocabulary/lookup")
                        .param("word", "   ")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/vocabulary/lookup/stream")
                        .param("word", "bad/word")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        verifyNoInteractions(lookupService);
    }
}
