package com.parrotalk.backend.reading;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupResponseDto;
import com.parrotalk.backend.dto.reading.ReadingParagraphDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.security.JwtUtils;
import com.parrotalk.backend.service.AiCoreClient;
import com.parrotalk.backend.service.reading.ReadingParsedStructureValidator;
import com.parrotalk.backend.service.reading.ReadingParserAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end integration tests for IELTS Reading endpoints, session lifecycle,
 * AI upload/answer flows, and soft-delete quota preservation.
 *
 * @author MinhTuMTN
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReadingIntegrationTest {

    /** Mocked Resend email client */
    @MockitoBean
    private ResendClient resendClient;

    /** Mocked Redis connection factory */
    @MockitoBean
    private ConnectionFactory connectionFactory;

    /** Mocked Redis string template */
    @MockitoBean
    private StringRedisTemplate redisTemplate;

    /** Mocked AI core client for deterministic test stubbing */
    @MockitoBean
    private AiCoreClient aiCoreClient;

    /** Spring web application context for MockMvc setup */
    @Autowired
    private WebApplicationContext context;

    /** JWT token generator for authenticated test requests */
    @Autowired
    private JwtUtils jwtUtils;

    /** User repository for creating test users */
    @Autowired
    private UserRepository userRepository;

    /** Reading test repository */
    @Autowired
    private ReadingTestRepository readingTestRepository;

    /** Structure validator for seeding sample reading tests in test DB */
    @Autowired
    private ReadingParsedStructureValidator structureValidator;

    /** JSON mapper */
    @Autowired
    private ObjectMapper objectMapper;

    /** Configured MockMvc client */
    private MockMvc mockMvc;

    /** Test user entity */
    private User regularUser;

    /** Bearer JWT for {@link #regularUser} */
    private String userJwt;

    /**
     * Initializes MockMvc with Spring Security, seeds sample reading tests, and creates a test user.
     */
    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        seedSampleTestsForTest();

        regularUser = userRepository.save(User.builder()
                .email("reader-" + UUID.randomUUID() + "@parrotalk.test")
                .fullName("Reading Learner")
                .role(Role.USER)
                .emailVerified(true)
                .enabled(true)
                .build());
        userJwt = jwtUtils.generateToken(regularUser);
    }

    /**
     * Verifies unauthenticated requests are rejected and an authenticated user can slice passage practice
     * with zero spoiler leaks before submission.
     *
     * @throws Exception if MockMvc request fails
     */
    @Test
    void unauthenticatedRequestsAreRejectedAndAuthenticatedUserCanSlicePassagePracticeWithZeroSpoilerLeakBeforeSubmit() throws Exception {
        // 0. Unauthenticated requests to Reading endpoints are rejected
        mockMvc.perform(get("/api/reading/tests"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/reading/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        // 1. Authenticated catalog list returns seeded tests
        MvcResult listRes = mockMvc.perform(get("/api/reading/tests")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.content", hasSize(greaterThanOrEqualTo(4))))
                .andReturn();

        JsonNode listJson = objectMapper.readTree(listRes.getResponse().getContentAsString());
        String fullMockId = null;
        for (JsonNode item : listJson.path("result").path("content")) {
            if (item.path("passageCount").asInt() == 3) {
                fullMockId = item.path("id").asText();
                break;
            }
        }
        assertThat(fullMockId).isNotNull();

        // 2. Authenticated user starts Mode 1 EXAM session selecting ONLY Passage 2 (questions 14..26)
        MvcResult startRes = mockMvc.perform(post("/api/reading/sessions")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "testId", fullMockId,
                                "mode", ReadingPracticeMode.EXAM.name(),
                                "selectedPassageNumbers", List.of(2)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.mode").value("EXAM"))
                .andExpect(jsonPath("$.result.timerMode").value("COUNTDOWN"))
                .andExpect(jsonPath("$.result.timeLimitSeconds").value(1200))
                .andExpect(jsonPath("$.result.passages", hasSize(1)))
                .andExpect(jsonPath("$.result.passages[0].passageNumber").value(2))
                .andExpect(jsonPath("$.result.answerKey").value(nullValue()))
                .andExpect(jsonPath("$.result.gradingResult").value(nullValue()))
                .andReturn();

        JsonNode sessionNode = objectMapper.readTree(startRes.getResponse().getContentAsString()).path("result");
        String sessionId = sessionNode.path("sessionId").asText();
        assertThat(sessionNode.has("guestToken")).isFalse();

        // 3. Auto-save answers & highlights as authenticated user
        mockMvc.perform(patch("/api/reading/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elapsedSeconds", 180,
                                "reviewFlags", List.of(15),
                                "userAnswers", Map.of(
                                        "14", "vi",
                                        "15", "iv",
                                        "21", "C",
                                        "22", "B",
                                        "23", "cisterns",
                                        "24", "loss"
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.answerKey").value(nullValue()));

        // 4. Reload session still hides answerKey while IN_PROGRESS
        mockMvc.perform(get("/api/reading/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value(ReadingSessionStatus.IN_PROGRESS.name()))
                .andExpect(jsonPath("$.result.elapsedSeconds").value(180))
                .andExpect(jsonPath("$.result.answerKey").value(nullValue()));

        // 5. Submit session -> grades answers, returns answerKey + evidence quotes
        mockMvc.perform(post("/api/reading/sessions/" + sessionId + "/submit")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.result.correctCount").value(6))
                .andExpect(jsonPath("$.result.totalQuestions").value(13))
                .andExpect(jsonPath("$.result.answerKey", hasSize(13)))
                .andExpect(jsonPath("$.result.gradingResult.questionResults", hasSize(13)));
    }

    /**
     * Verifies TXT upload without answers, attaching/AI-solving answers, and practicing in dictionary mode.
     *
     * @throws Exception if MockMvc request fails
     */
    @Test
    @SuppressWarnings("unchecked")
    void authenticatedUserCanUploadTxtWithoutAnswersThenAttachOrAiSolveAndPracticeInDictionaryMode() throws Exception {
        // Stub AiCoreClient for structured parsing + AI answer solving + contextual lookup
        ReadingParserAiService.ParsedTestAiPayload mockParsed = new ReadingParserAiService.ParsedTestAiPayload(
                "Urban Heat Islands",
                ReadingTestType.ACADEMIC,
                List.of(ReadingPassageDto.builder()
                        .passageNumber(1)
                        .title("Urban Heat Islands")
                        .paragraphs(List.of(
                                ReadingParagraphDto.builder()
                                        .id("p1-1")
                                        .text("Dark asphalt pavements absorb solar radiation and raise city night temperatures.")
                                        .build()
                        ))
                        .build()),
                List.of(ReadingQuestionGroupDto.builder()
                        .groupId("g1")
                        .passageNumber(1)
                        .questionType(ReadingQuestionType.TRUE_FALSE_NOT_GIVEN)
                        .startQuestion(1)
                        .endQuestion(1)
                        .instruction("Choose TRUE, FALSE, or NOT GIVEN.")
                        .questions(List.of(ReadingQuestionItemDto.builder()
                                .questionNumber(1)
                                .prompt("Dark road surfaces retain daytime solar heat at night.")
                                .build()))
                        .build()),
                List.of()
        );

        when(aiCoreClient.callAndValidate(
                anyList(), anyString(), anyString(), eq(ReadingParserAiService.ParsedTestAiPayload.class), any(Function.class)))
                .thenReturn(mockParsed);

        MockMultipartFile txtFile = new MockMultipartFile(
                "file",
                "urban-heat.txt",
                "text/plain",
                "Dark asphalt pavements absorb solar radiation and raise city night temperatures.\n1. Dark road surfaces retain daytime solar heat at night."
                        .getBytes(StandardCharsets.UTF_8));

        // 1. Upload file -> returns spoiler-free verification with MISSING answer source
        MvcResult uploadRes = mockMvc.perform(multipart("/api/reading/upload")
                        .file(txtFile)
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.title").value("Urban Heat Islands"))
                .andExpect(jsonPath("$.result.answerSource").value(ReadingAnswerSource.MISSING.name()))
                .andExpect(jsonPath("$.result.totalQuestions").value(1))
                .andExpect(jsonPath("$.result.answerKey").doesNotExist())
                .andReturn();

        String testId = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("result").path("testId").asText();

        // 2. Ask AI to solve missing answers with evidence quote
        ReadingParserAiService.AnswerKeyListPayload solvedPayload = new ReadingParserAiService.AnswerKeyListPayload(
                List.of(ReadingAnswerSpecDto.builder()
                        .questionNumber(1)
                        .correctAnswer("TRUE")
                        .acceptableAnswers(List.of("TRUE"))
                        .evidenceParagraphId("p1-1")
                        .evidenceQuote("Dark asphalt pavements absorb solar radiation and raise city night temperatures.")
                        .explanationVn("Nhựa đường tối màu hấp thụ bức xạ mặt trời làm tăng nhiệt độ ban đêm.")
                        .aiGenerated(true)
                        .build())
        );

        when(aiCoreClient.callAndValidate(
                anyList(), anyString(), anyString(), eq(ReadingParserAiService.AnswerKeyListPayload.class), any(Function.class)))
                .thenReturn(solvedPayload);

        mockMvc.perform(post("/api/reading/tests/" + testId + "/generate-answers")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.answerSource").value(ReadingAnswerSource.AI_GENERATED.name()))
                .andExpect(jsonPath("$.result.answeredCount").value(1));

        // 3. Start Mode 2 DICTIONARY session with UNTIMED clock
        MvcResult startRes = mockMvc.perform(post("/api/reading/sessions")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "testId", testId,
                                "mode", ReadingPracticeMode.DICTIONARY.name(),
                                "timerMode", ReadingTimerMode.UNTIMED.name()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.mode").value("DICTIONARY"))
                .andExpect(jsonPath("$.result.timerMode").value("UNTIMED"))
                .andReturn();

        String sessionId = objectMapper.readTree(startRes.getResponse().getContentAsString())
                .path("result").path("sessionId").asText();

        // 4. Contextual lookup works for authenticated Mode 2 learner
        when(aiCoreClient.callAndValidate(
                anyList(), anyString(), anyString(), eq(ReadingContextualLookupResponseDto.class), any(Function.class)))
                .thenReturn(ReadingContextualLookupResponseDto.builder()
                        .selectionText("absorb")
                        .contextualMeaningVn("hấp thụ (năng lượng/nhiệt)")
                        .partOfSpeechOrType("verb")
                        .grammarOrNuanceNoteVn("Dùng với danh từ radiation/heat")
                        .paraphraseIeltsEn("soak up, retain")
                        .build());

        mockMvc.perform(post("/api/reading/contextual-lookup")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "selectionText", "absorb",
                                "contextSentence", "Dark asphalt pavements absorb solar radiation.",
                                "passageTitle", "Urban Heat Islands"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.contextualMeaningVn").value("hấp thụ (năng lượng/nhiệt)"));

        // 5. Submit session & verify AI-generated flag persists in grading result
        mockMvc.perform(post("/api/reading/sessions/" + sessionId + "/submit")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "userAnswers", Map.of("1", "TRUE"),
                                "elapsedSeconds", 45
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.correctCount").value(1))
                .andExpect(jsonPath("$.result.gradingResult.questionResults[0].aiGenerated").value(true));
    }

    /**
     * Verifies AI question explanation caching, soft-delete quota preservation, and seed slug safety.
     *
     * @throws Exception if MockMvc request fails
     */
    @Test
    @SuppressWarnings("unchecked")
    void explainQuestionPersistsOnReloadAndSoftDeletesPreserveQuotaAndSeedSlugSafety() throws Exception {
        ReadingParserAiService.ParsedTestAiPayload mockParsed = new ReadingParserAiService.ParsedTestAiPayload(
                "Tidal Barrages",
                ReadingTestType.ACADEMIC,
                List.of(ReadingPassageDto.builder()
                        .passageNumber(1)
                        .title("Tidal Barrages")
                        .paragraphs(List.of(
                                ReadingParagraphDto.builder()
                                        .id("p1-1")
                                        .text("Tidal barrages harvest estuarine range without consuming fossil fuels.")
                                        .build()
                        ))
                        .build()),
                List.of(ReadingQuestionGroupDto.builder()
                        .groupId("g1")
                        .passageNumber(1)
                        .questionType(ReadingQuestionType.TRUE_FALSE_NOT_GIVEN)
                        .startQuestion(1)
                        .endQuestion(1)
                        .instruction("Choose TRUE, FALSE, or NOT GIVEN.")
                        .questions(List.of(ReadingQuestionItemDto.builder()
                                .questionNumber(1)
                                .prompt("Tidal barrages require fossil fuel combustion.")
                                .build()))
                        .build()),
                List.of(ReadingAnswerSpecDto.builder()
                        .questionNumber(1)
                        .correctAnswer("FALSE")
                        .build())
        );

        when(aiCoreClient.callAndValidate(
                anyList(), anyString(), anyString(), eq(ReadingParserAiService.ParsedTestAiPayload.class), any(Function.class)))
                .thenReturn(mockParsed);

        MvcResult uploadRes = mockMvc.perform(post("/api/reading/upload-text")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Tidal Barrages",
                                "testType", ReadingTestType.ACADEMIC.name(),
                                "rawText", "Tidal barrages harvest estuarine range.\n1. Tidal barrages require fossil fuel combustion."
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        String testId = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("result").path("testId").asText();

        MvcResult startRes = mockMvc.perform(post("/api/reading/sessions")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "testId", testId,
                                "mode", ReadingPracticeMode.EXAM.name()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String sessionId = objectMapper.readTree(startRes.getResponse().getContentAsString())
                .path("result").path("sessionId").asText();

        mockMvc.perform(post("/api/reading/sessions/" + sessionId + "/submit")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("userAnswers", Map.of("1", "FALSE")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.gradingResult.questionResults[0].explanationVn").value(nullValue()));

        // Stub on-demand AI explanation -> call explain-question -> reload submitted session must reflect explanation
        when(aiCoreClient.callAndValidate(
                anyList(), anyString(), anyString(), eq(ReadingAnswerSpecDto.class), any(Function.class)))
                .thenReturn(ReadingAnswerSpecDto.builder()
                        .questionNumber(1)
                        .correctAnswer("FALSE")
                        .evidenceParagraphId("p1-1")
                        .evidenceQuote("without consuming fossil fuels")
                        .explanationVn("Bài đọc nêu đập thủy triều không tiêu thụ nhiên liệu hóa thạch.")
                        .build());

        mockMvc.perform(post("/api/reading/tests/" + testId + "/explain-question")
                        .header("Authorization", "Bearer " + userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("questionNumber", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.explanationVn", is("Bài đọc nêu đập thủy triều không tiêu thụ nhiên liệu hóa thạch.")));

        mockMvc.perform(get("/api/reading/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.gradingResult.questionResults[0].explanationVn",
                        is("Bài đọc nêu đập thủy triều không tiêu thụ nhiên liệu hóa thạch.")))
                .andExpect(jsonPath("$.result.gradingResult.questionResults[0].evidenceQuote",
                        is("without consuming fossil fuels")));

        // Soft-deleting the uploaded test cascades to its sessions (history endpoint returns empty cleanly)
        // while still counting toward 24h daily upload quota
        mockMvc.perform(delete("/api/reading/tests/" + testId)
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/reading/sessions")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.content", hasSize(0)));

        assertThat(readingTestRepository.countUploadsByOwnerSince(
                regularUser.getId(), LocalDateTime.now().minusHours(24))).isEqualTo(1L);
    }

    @Test
    void listPublicCategoriesAndFilterTestsByCategoryAndPagination() throws Exception {
        List<ReadingTest> all = readingTestRepository.findAll();
        assertThat(all).isNotEmpty();

        ReadingTest base = all.get(0);
        ReadingTest academicExtra = readingTestRepository.save(ReadingTest.builder()
                .title("Cambridge 18 Academic Test 1")
                .testType(ReadingTestType.ACADEMIC)
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.READY)
                .sourceType(ReadingSourceType.SYSTEM_SEED)
                .passageCount(base.getPassageCount())
                .totalQuestions(base.getTotalQuestions())
                .recommendedTimeMinutes(60)
                .answerSource(ReadingAnswerSource.CURATED)
                .passagesJson(base.getPassagesJson())
                .questionGroupsJson(base.getQuestionGroupsJson())
                .answerKeyJson(base.getAnswerKeyJson())
                .questionTypeTags(base.getQuestionTypeTags())
                .category("Cambridge Academic")
                .cefrLevel("C1")
                .build());

        ReadingTest academicExtra2 = readingTestRepository.save(ReadingTest.builder()
                .title("Cambridge 18 Academic Test 2")
                .testType(ReadingTestType.ACADEMIC)
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.READY)
                .sourceType(ReadingSourceType.SYSTEM_SEED)
                .passageCount(base.getPassageCount())
                .totalQuestions(base.getTotalQuestions())
                .recommendedTimeMinutes(60)
                .answerSource(ReadingAnswerSource.CURATED)
                .passagesJson(base.getPassagesJson())
                .questionGroupsJson(base.getQuestionGroupsJson())
                .answerKeyJson(base.getAnswerKeyJson())
                .questionTypeTags(base.getQuestionTypeTags())
                .category("Cambridge Academic")
                .cefrLevel("B2")
                .build());

        readingTestRepository.save(ReadingTest.builder()
                .title("Cambridge 18 General Test 1")
                .testType(ReadingTestType.GENERAL_TRAINING)
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.READY)
                .sourceType(ReadingSourceType.SYSTEM_SEED)
                .passageCount(base.getPassageCount())
                .totalQuestions(base.getTotalQuestions())
                .recommendedTimeMinutes(60)
                .answerSource(ReadingAnswerSource.CURATED)
                .passagesJson(base.getPassagesJson())
                .questionGroupsJson(base.getQuestionGroupsJson())
                .answerKeyJson(base.getAnswerKeyJson())
                .questionTypeTags(base.getQuestionTypeTags())
                .category("Cambridge General")
                .cefrLevel("B1")
                .build());

        mockMvc.perform(get("/api/reading/categories")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(2)))
                .andExpect(jsonPath("$.result[0].category", is("Cambridge Academic")))
                .andExpect(jsonPath("$.result[0].testCount", is(2)))
                .andExpect(jsonPath("$.result[1].category", is("Cambridge General")))
                .andExpect(jsonPath("$.result[1].testCount", is(1)));

        mockMvc.perform(get("/api/reading/categories")
                        .param("testType", "GENERAL_TRAINING")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(1)))
                .andExpect(jsonPath("$.result[0].category", is("Cambridge General")));

        mockMvc.perform(get("/api/reading/tests")
                        .param("category", "Cambridge Academic")
                        .param("page", "0")
                        .param("size", "1")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.totalElements", is(2)))
                .andExpect(jsonPath("$.result.totalPages", is(2)))
                .andExpect(jsonPath("$.result.content", hasSize(1)))
                .andExpect(jsonPath("$.result.content[0].category", is("Cambridge Academic")));

        mockMvc.perform(get("/api/reading/tests")
                        .param("cefrLevel", "B2")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.totalElements", is(1)))
                .andExpect(jsonPath("$.result.content", hasSize(1)))
                .andExpect(jsonPath("$.result.content[0].cefrLevel", is("B2")))
                .andExpect(jsonPath("$.result.content[0].title", is("Cambridge 18 Academic Test 2")));

        assertThat(academicExtra.getId()).isNotEqualTo(academicExtra2.getId());
    }

    private void seedSampleTestsForTest() throws Exception {
        if (readingTestRepository.count() > 0) {
            return;
        }
        ClassPathResource resource = new ClassPathResource("db/data/reading_samples.json");
        List<ReadingSampleDataVerificationTest.SampleTestSeed> seeds;
        try (InputStream is = resource.getInputStream()) {
            seeds = objectMapper.readValue(is, new TypeReference<>() {});
        }
        for (ReadingSampleDataVerificationTest.SampleTestSeed seed : seeds) {
            ReadingParsedStructureValidator.NormalizedReadingTest normalized = structureValidator.normalize(
                    seed.getTitle(),
                    seed.getTestType(),
                    seed.getPassages(),
                    seed.getQuestionGroups(),
                    seed.getAnswerKey(),
                    List.of());
            Set<String> tags = new LinkedHashSet<>();
            normalized.getQuestionGroups().forEach(g -> tags.add(g.getQuestionType().name()));

            ReadingTest entity = ReadingTest.builder()
                    .owner(null)
                    .title(normalized.getTitle())
                    .testType(normalized.getTestType())
                    .visibility(ReadingTestVisibility.PUBLIC)
                    .status(ReadingTestStatus.READY)
                    .sourceType(ReadingSourceType.SYSTEM_SEED)
                    .sourceFileName(null)
                    .passageCount(normalized.getPassages().size())
                    .totalQuestions(normalized.getTotalQuestions())
                    .recommendedTimeMinutes(seed.getRecommendedTimeMinutes() > 0
                            ? seed.getRecommendedTimeMinutes()
                            : normalized.getRecommendedTimeMinutes())
                    .answerSource(ReadingAnswerSource.CURATED)
                    .passagesJson(objectMapper.writeValueAsString(normalized.getPassages()))
                    .questionGroupsJson(objectMapper.writeValueAsString(normalized.getQuestionGroups()))
                    .answerKeyJson(objectMapper.writeValueAsString(normalized.getAnswerKey()))
                    .questionTypeTags(String.join(",", tags))
                    .build();
            readingTestRepository.save(entity);
        }
    }
}
