package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.controller.VocabularyLookupController;
import com.parrotalk.backend.dto.lookup.LookupProgressEvent;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.GlobalExceptionHandler;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.exception.VocabularyNotFoundException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class VocabularyLookupStreamServiceTest {

    @Mock
    private VocabularyLookupService lookupService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        VocabularyLookupStreamService streamService = new VocabularyLookupStreamService(lookupService, Runnable::run);
        VocabularyLookupController controller = new VocabularyLookupController(lookupService, streamService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void streamLookup_WhenFound_EmitsProgressAndResultEvents() throws Exception {
        VocabularyLookupResponse response = new VocabularyLookupResponse(
                UUID.randomUUID(), "story", "story", null, "câu chuyện", "IMPORT_JSON", true,
                "groq:openai/gpt-oss-120b", null, List.of("stories"), List.of(), List.of(), List.of(), List.of(), List.of(), null);

        doAnswer(inv -> {
            Consumer<LookupProgressEvent> consumer = inv.getArgument(3);
            consumer.accept(new LookupProgressEvent("LOOKUP_DB", "Đang tra cứu trong kho từ vựng..."));
            consumer.accept(new LookupProgressEvent("DONE", "Hoàn tất!"));
            return response;
        }).when(lookupService).lookup(eq("story"), isNull(), nullable(User.class), any());

        MvcResult mvcResult = mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "story"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:progress");
        assertThat(body).contains("LOOKUP_DB");
        assertThat(body).contains("event:result");
        assertThat(body).contains("\"word\":\"story\"");
    }

    @Test
    void streamLookup_WhenNotFound_EmitsNotFoundEvent() throws Exception {
        when(lookupService.lookup(eq("stroy"), isNull(), nullable(User.class), any()))
                .thenThrow(new VocabularyNotFoundException("stroy", List.of("story"), "Không tìm thấy từ trong từ điển."));

        MvcResult mvcResult = mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "stroy"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:not_found");
        assertThat(body).contains("\"suggestions\":[\"story\"]");
    }

    @Test
    void streamLookup_WhenRateLimited_EmitsRateLimitedEvent() throws Exception {
        when(lookupService.lookup(eq("ephemeral"), isNull(), nullable(User.class), any()))
                .thenThrow(new RateLimitExceededException(30L, "Quá giới hạn tra cứu."));

        MvcResult mvcResult = mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "ephemeral"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:rate_limited");
        assertThat(body).contains("\"retryAfterSeconds\":30");
    }

    @Test
    void streamLookup_WhenParroTalkException_EmitsErrorEventWithMessage() throws Exception {
        when(lookupService.lookup(eq("bad/word"), isNull(), nullable(User.class), any()))
                .thenThrow(new ParroTalkException("Từ tra cứu không hợp lệ", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST));

        MvcResult mvcResult = mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "bad/word"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:error");
        assertThat(body).contains("Từ tra cứu không hợp lệ");
    }

    @Test
    void streamLookup_WhenUnexpectedException_MasksDetailsAndCompletesCleanly() throws Exception {
        when(lookupService.lookup(eq("boom"), isNull(), nullable(User.class), any()))
                .thenThrow(new RuntimeException("JDBC connection refused: internal host"));

        MvcResult mvcResult = mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "boom"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:error");
        assertThat(body).contains(ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage());
        assertThat(body).doesNotContain("JDBC");
    }

    @Test
    void streamLookup_WhenExecutorRejects_EmitsBusyErrorEventAndCompletes() throws Exception {
        Executor rejectingExecutor = command -> {
            throw new RejectedExecutionException("Queue full");
        };
        VocabularyLookupStreamService saturatedStreamService =
                new VocabularyLookupStreamService(lookupService, rejectingExecutor);
        MockMvc saturatedMvc = MockMvcBuilders.standaloneSetup(
                        new VocabularyLookupController(lookupService, saturatedStreamService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        MvcResult mvcResult = saturatedMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "story"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = saturatedMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:error");
        assertThat(body).contains(ErrorCode.VOCABULARY_LOOKUP_BUSY.getMessage());
    }
}
