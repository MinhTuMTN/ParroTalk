package com.parrotalk.backend.ielts;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.controller.IeltsWritingController;
import com.parrotalk.backend.controller.cms.AdminIeltsPromptController;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ielts.IeltsAnalyticsDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsQuotaStatusDto;
import com.parrotalk.backend.dto.ielts.IeltsStartTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto;
import com.parrotalk.backend.dto.ielts.IeltsTestResponseDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.GlobalExceptionHandler;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.ielts.service.AdminIeltsPromptService;
import com.parrotalk.backend.ielts.service.IeltsWritingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IeltsWritingControllerTest {

    private MockMvc mockMvc;
    private IeltsWritingService ieltsWritingService;
    private AdminIeltsPromptService adminPromptService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private User currentUser;

    @BeforeEach
    void setUp() {
        ieltsWritingService = mock(IeltsWritingService.class);
        adminPromptService = mock(AdminIeltsPromptService.class);

        IeltsWritingController userController = new IeltsWritingController(ieltsWritingService);
        AdminIeltsPromptController adminController = new AdminIeltsPromptController(adminPromptService, ieltsWritingService);

        mockMvc = MockMvcBuilders.standaloneSetup(userController, adminController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        currentUser = User.builder()
                .id(UUID.randomUUID())
                .email("learner@parrotalk.com")
                .fullName("Learner")
                .role(Role.USER)
                .enabled(true)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(currentUser, null, currentUser.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listsPromptsStartsTestAndGradesSubmission() throws Exception {
        UUID promptId = UUID.randomUUID();
        IeltsPromptDto promptDto = IeltsPromptDto.builder()
                .id(promptId)
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Remote Work")
                .topic("Work")
                .promptText("Discuss remote work.")
                .minWords(250)
                .recommendedMinutes(40)
                .published(true)
                .build();

        when(ieltsWritingService.listPrompts(any(), any(), any(), any(), any(), any(), eq(0), eq(20)))
                .thenReturn(PageResponse.<IeltsPromptDto>builder()
                        .content(List.of(promptDto))
                        .totalElements(1)
                        .totalPages(1)
                        .page(0)
                        .size(20)
                        .build());

        mockMvc.perform(get("/api/ielts-writing/prompts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.result.content[0].title").value("Remote Work"));

        UUID testId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        IeltsTestResponseDto startedTest = IeltsTestResponseDto.builder()
                .id(testId)
                .module(IeltsModule.ACADEMIC)
                .testMode(IeltsTestMode.SINGLE_TASK)
                .practiceMode(IeltsPracticeMode.STRICT_EXAM)
                .submissions(List.of(IeltsSubmissionDetailDto.builder()
                        .id(submissionId)
                        .testId(testId)
                        .prompt(promptDto)
                        .status(IeltsSubmissionStatus.DRAFT)
                        .build()))
                .build();

        when(ieltsWritingService.startTest(any(), any())).thenReturn(startedTest);

        IeltsStartTestRequest startReq = IeltsStartTestRequest.builder()
                .module(IeltsModule.ACADEMIC)
                .testMode(IeltsTestMode.SINGLE_TASK)
                .practiceMode(IeltsPracticeMode.STRICT_EXAM)
                .promptId(promptId)
                .build();

        mockMvc.perform(post("/api/ielts-writing/tests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.id").value(testId.toString()));

        when(ieltsWritingService.gradeSubmission(eq(submissionId), any(), any()))
                .thenReturn(IeltsSubmissionDetailDto.builder()
                        .id(submissionId)
                        .overallBand(7.0)
                        .taTrBand(7)
                        .ccBand(7)
                        .lrBand(7)
                        .graBand(7)
                        .status(IeltsSubmissionStatus.GRADED)
                        .build());

        mockMvc.perform(post("/api/ielts-writing/submissions/" + submissionId + "/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"essayText\":\"Full academic response.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.overallBand").value(7.0));
    }

    @Test
    void handlesQuotaExceededAndAnalyticsAndAdminPromptCreation() throws Exception {
        UUID subId = UUID.randomUUID();
        when(ieltsWritingService.gradeSubmission(eq(subId), any(), any()))
                .thenThrow(new RateLimitExceededException(3600L, "Daily limit reached"));

        mockMvc.perform(post("/api/ielts-writing/submissions/" + subId + "/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "3600"));

        when(ieltsWritingService.getAnalytics(any())).thenReturn(
                IeltsAnalyticsDto.builder()
                        .totalGradedSubmissions(4L)
                        .averageOverallBand(6.5)
                        .bestOverallBand(7.5)
                        .quota(IeltsQuotaStatusDto.builder().usedToday(1).dailyLimit(5).remainingToday(4).build())
                        .build());

        mockMvc.perform(get("/api/ielts-writing/analytics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.bestOverallBand").value(7.5))
                .andExpect(jsonPath("$.result.quota.remainingToday").value(4));

        // Admin create prompt endpoint delegates properly
        when(adminPromptService.createPrompt(any())).thenReturn(
                IeltsPromptDto.builder().id(UUID.randomUUID()).title("Admin Prompt").build());

        mockMvc.perform(post("/api/admin/ielts-writing/prompts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "module":"ACADEMIC",
                                  "taskType":"TASK_2",
                                  "questionType":"OPINION",
                                  "title":"Admin Prompt",
                                  "promptText":"Discuss global transport."
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.title").value("Admin Prompt"));
        verify(adminPromptService).createPrompt(any());
    }
}
