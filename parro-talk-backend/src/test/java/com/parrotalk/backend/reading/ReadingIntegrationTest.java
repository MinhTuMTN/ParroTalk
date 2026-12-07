package com.parrotalk.backend.reading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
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
import com.parrotalk.backend.service.reading.ReadingParserAiService;
import com.parrotalk.backend.service.reading.ReadingSampleDataInitializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReadingIntegrationTest {

    @MockitoBean
    private ResendClient resendClient;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    @MockitoBean
    private AiCoreClient aiCoreClient;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ReadingTestRepository readingTestRepository;

    @Autowired
    private ReadingSampleDataInitializer sampleDataInitializer;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private User regularUser;
    private String userJwt;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        sampleDataInitializer.seedSamples();

        regularUser = userRepository.save(User.builder()
                .email("reader-" + UUID.randomUUID() + "@parrotalk.test")
                .fullName("Reading Learner")
                .role(Role.USER)
                .emailVerified(true)
                .enabled(true)
                .build());
        userJwt = jwtUtils.generateToken(regularUser);
    }

    @Test
    void publicCatalogLoadsAndGuestCanSlicePassagePracticeWithZeroSpoilerLeakBeforeSubmit() throws Exception {
        // 1. Public list returns seeded tests
        MvcResult listRes = mockMvc.perform(get("/api/reading/tests"))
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

        // 2. Guest starts Mode 1 EXAM session selecting ONLY Passage 2 (questions 14..26)
        MvcResult startRes = mockMvc.perform(post("/api/reading/sessions")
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
        String guestToken = sessionNode.path("guestToken").asText();
        assertThat(guestToken).isNotBlank();

        // 3. Auto-save answers & highlights using X-Reading-Guest-Token
        mockMvc.perform(patch("/api/reading/sessions/" + sessionId)
                        .header("X-Reading-Guest-Token", guestToken)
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
                        .header("X-Reading-Guest-Token", guestToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value(ReadingSessionStatus.IN_PROGRESS.name()))
                .andExpect(jsonPath("$.result.elapsedSeconds").value(180))
                .andExpect(jsonPath("$.result.answerKey").value(nullValue()));

        // 5. Submit session -> grades answers, returns answerKey + evidence quotes
        mockMvc.perform(post("/api/reading/sessions/" + sessionId + "/submit")
                        .header("X-Reading-Guest-Token", guestToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.result.correctCount").value(6))
                .andExpect(jsonPath("$.result.totalQuestions").value(13))
                .andExpect(jsonPath("$.result.answerKey", hasSize(13)))
                .andExpect(jsonPath("$.result.gradingResult.questionResults", hasSize(13)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void authenticatedUserCanUploadTxtWithoutAnswersThenAttachOrAiSolveAndPracticeInDictionaryMode() throws Exception {
        // Stub AiCoreClient for structured parsing + AI answer solving + contextual lookup
        ReadingParserAiService.ParsedTestAiPayload mockParsed = new ReadingParserAiService.ParsedTestAiPayload(
                "Urban Heat Islands",
                "Short passage on urban cooling",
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

    @Test
    @SuppressWarnings("unchecked")
    void explainQuestionPersistsOnReloadAndSoftDeletesPreserveQuotaAndSeedSlugSafety() throws Exception {
        ReadingParserAiService.ParsedTestAiPayload mockParsed = new ReadingParserAiService.ParsedTestAiPayload(
                "Tidal Barrages",
                "Marine engineering passage",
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

        // Soft-deleting a seeded test must not break idempotent re-seeding on startup
        ReadingTest seededTest = readingTestRepository.findAll().stream()
                .filter(ReadingTest::isSystemSeed)
                .findFirst()
                .orElseThrow();
        readingTestRepository.softDeleteById(seededTest.getId());

        sampleDataInitializer.seedSamples();
    }
}
