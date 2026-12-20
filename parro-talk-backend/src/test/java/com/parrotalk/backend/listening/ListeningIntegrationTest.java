package com.parrotalk.backend.listening;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.client.ResendClient;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupResponseDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.dto.listening.ListeningTranscriptSegmentDto;
import com.parrotalk.backend.entity.ListeningTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.repository.ListeningTestRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.security.JwtUtils;
import com.parrotalk.backend.service.AudioTaskProducer;
import com.parrotalk.backend.service.StorageService;
import com.parrotalk.backend.service.listening.ListeningParsedStructureValidator;
import com.parrotalk.backend.service.listening.ListeningParserAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ListeningIntegrationTest {

    @MockitoBean
    private ResendClient resendClient;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    @MockitoBean
    private StorageService storageService;

    @MockitoBean
    private AudioTaskProducer audioTaskProducer;

    @MockitoBean
    private ListeningParserAiService listeningParserAiService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ListeningTestRepository listeningTestRepository;

    @Autowired
    private ListeningParsedStructureValidator structureValidator;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private User user;
    private String jwt;
    private ListeningTest publicTest;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        user = userRepository.save(User.builder()
                .email("listener-" + UUID.randomUUID() + "@parrotalk.test")
                .fullName("Listening Learner")
                .role(Role.USER)
                .emailVerified(true)
                .enabled(true)
                .build());
        jwt = jwtUtils.generateToken(user);

        List<ListeningPartDto> parts = List.of(
                ListeningPartDto.builder()
                        .partNumber(1)
                        .title("Part 1: Hotel Booking")
                        .audioUrl("/audio/test-p1.wav")
                        .durationSeconds(60)
                        .transcriptSegments(List.of(
                                ListeningTranscriptSegmentDto.builder()
                                        .id("p1-s1")
                                        .speaker("Agent")
                                        .text("Your check-in time is 2:30 p.m. and the price is £45.")
                                        .startTime(0.0)
                                        .endTime(12.0)
                                        .build()
                        ))
                        .build()
        );
        List<ListeningQuestionGroupDto> groups = List.of(
                ListeningQuestionGroupDto.builder()
                        .groupId("g1")
                        .partNumber(1)
                        .questionType(ListeningQuestionType.FORM_COMPLETION)
                        .startQuestion(1)
                        .endQuestion(2)
                        .instruction("Complete the form.")
                        .wordLimitInstruction("ONE WORD AND/OR A NUMBER")
                        .contentTemplate("Check-in: {{1}}\nPrice: {{2}}")
                        .questions(List.of(
                                ListeningQuestionItemDto.builder().questionNumber(1).prompt("Check-in").wordLimit(1).numberAllowed(true).build(),
                                ListeningQuestionItemDto.builder().questionNumber(2).prompt("Price").wordLimit(1).numberAllowed(true).build()
                        ))
                        .build()
        );
        List<ListeningAnswerSpecDto> answers = List.of(
                ListeningAnswerSpecDto.builder()
                        .questionNumber(1)
                        .correctAnswer("2:30")
                        .evidenceSegmentId("p1-s1")
                        .evidenceTimestampSec(0.0)
                        .evidenceQuote("check-in time is 2:30 p.m.")
                        .explanationVn("Giờ check-in là 2:30 chiều.")
                        .build(),
                ListeningAnswerSpecDto.builder()
                        .questionNumber(2)
                        .correctAnswer("£45")
                        .evidenceSegmentId("p1-s1")
                        .evidenceTimestampSec(0.0)
                        .evidenceQuote("the price is £45")
                        .explanationVn("Giá là £45.")
                        .build()
        );

        publicTest = listeningTestRepository.save(ListeningTest.builder()
                .title("Integration Listening Showcase")
                .category("IDP Showcase")
                .cefrLevel("B2")
                .visibility(ListeningTestVisibility.PUBLIC)
                .status(ListeningTestStatus.READY)
                .sourceType(ListeningSourceType.SYSTEM_SEED)
                .audioMode(ListeningAudioMode.PER_PART)
                .audioDurationSeconds(60)
                .partCount(1)
                .totalQuestions(2)
                .recommendedTimeMinutes(3)
                .answerSource(ListeningAnswerSource.CURATED)
                .transcriptStatus(ListeningTranscriptStatus.READY)
                .partsJson(objectMapper.writeValueAsString(parts))
                .questionGroupsJson(objectMapper.writeValueAsString(groups))
                .answerKeyJson(objectMapper.writeValueAsString(answers))
                .questionTypeTags("FORM_COMPLETION")
                .build());
    }

    @Test
    void examModeStripsTranscriptAdds2MinReviewAndUnlocksAfterSubmit() throws Exception {
        mockMvc.perform(get("/api/listening/tests"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/listening/tests")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.content[0].title").value("Integration Listening Showcase"));

        // Start Mode 1 (EXAM)
        MvcResult startRes = mockMvc.perform(post("/api/listening/sessions")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "testId", publicTest.getId().toString(),
                                "mode", ListeningPracticeMode.EXAM.name(),
                                "selectedPartNumbers", List.of(1)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.mode").value("EXAM"))
                .andExpect(jsonPath("$.result.timeLimitSeconds").value(180)) // 60s audio + 120s check
                .andExpect(jsonPath("$.result.parts[0].transcriptSegments", hasSize(0)))
                .andExpect(jsonPath("$.result.answerKey").doesNotExist())
                .andReturn();

        String sessionId = objectMapper.readTree(startRes.getResponse().getContentAsString())
                .path("result").path("sessionId").asText();

        // Auto-save progress with free note and equivalent IELTS Listening answers
        mockMvc.perform(patch("/api/listening/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "userAnswers", Map.of("1", "2.30", "2", "45 pounds"),
                                "freeNotes", List.of(Map.of("id", "n1", "partNumber", 1, "text", "Remember currency", "createdAt", "2026-12-20T00:00:00Z")),
                                "audioPositionSeconds", 25.5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.freeNotes", hasSize(1)));

        // Submit session -> transcript unlocks, grading scores 2/2 = Band 9.0
        mockMvc.perform(post("/api/listening/sessions/" + sessionId + "/submit")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.result.correctCount").value(2))
                .andExpect(jsonPath("$.result.totalQuestions").value(2))
                .andExpect(jsonPath("$.result.estimatedBand").value(9.0))
                .andExpect(jsonPath("$.result.parts[0].transcriptSegments", hasSize(1)))
                .andExpect(jsonPath("$.result.gradingResult.questionResults[0].evidenceTimestampSec").value(0.0));
    }

    @Test
    void practiceModeKeepsTranscriptAndSupportsContextualLookupAndUploadDelete() throws Exception {
        // Practice mode exposes transcript immediately
        mockMvc.perform(post("/api/listening/sessions")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "testId", publicTest.getId().toString(),
                                "mode", ListeningPracticeMode.PRACTICE.name(),
                                "timerMode", "COUNTUP",
                                "selectedPartNumbers", List.of(1)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.parts[0].transcriptSegments", hasSize(1)));

        // Contextual lookup
        when(listeningParserAiService.lookupContextualMeaning(any(), any()))
                .thenReturn(ListeningContextualLookupResponseDto.builder()
                        .selectionText("check-in")
                        .contextualMeaningVn("làm thủ tục nhận phòng")
                        .partOfSpeechOrType("noun")
                        .build());

        mockMvc.perform(post("/api/listening/contextual-lookup")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "selectionText", "check-in",
                                "contextSentence", "Your check-in time is 2:30 p.m."
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.contextualMeaningVn").value("làm thủ tục nhận phòng"));

        // Upload pasted test + confirm + delete
        var normalized = structureValidator.normalize(
                "My Uploaded Listening",
                ListeningAudioMode.SINGLE_COMBINED,
                "https://cdn.example.com/a.mp3",
                120,
                List.of(ListeningPartDto.builder().partNumber(1).title("Part 1").build()),
                List.of(ListeningQuestionGroupDto.builder()
                        .partNumber(1)
                        .questionType(ListeningQuestionType.SHORT_ANSWER)
                        .instruction("Answer briefly.")
                        .questions(List.of(ListeningQuestionItemDto.builder().questionNumber(1).prompt("Name?").build()))
                        .build()),
                List.of(),
                List.of()
        );
        when(listeningParserAiService.parseStructureFromDocument(any(), any(), any(), anyInt(), any(), any(), any(), any(), any()))
                .thenReturn(normalized);

        MvcResult uploadRes = mockMvc.perform(post("/api/listening/upload-text")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "My Uploaded Listening",
                                "audioUrl", "https://cdn.example.com/a.mp3",
                                "rawText", "1. Name? ____"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value("PENDING_REVIEW"))
                .andReturn();

        String newTestId = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("result").path("testId").asText();

        mockMvc.perform(post("/api/listening/tests/" + newTestId + "/confirm")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.status").value("READY"));

        mockMvc.perform(delete("/api/listening/tests/" + newTestId)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        assertThat(listeningTestRepository.findById(UUID.fromString(newTestId))).isEmpty();
    }
}
