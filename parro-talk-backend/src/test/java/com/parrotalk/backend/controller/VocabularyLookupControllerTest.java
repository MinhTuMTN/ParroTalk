package com.parrotalk.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyRequest;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyResponse;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.GlobalExceptionHandler;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.exception.VocabularyNotFoundException;
import com.parrotalk.backend.service.VocabularyLookupService;
import com.parrotalk.backend.service.VocabularyLookupStreamService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@ExtendWith(MockitoExtension.class)
class VocabularyLookupControllerTest {

    @Mock
    private VocabularyLookupService lookupService;

    @Mock
    private VocabularyLookupStreamService lookupStreamService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        VocabularyLookupController controller = new VocabularyLookupController(lookupService, lookupStreamService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        objectMapper = new ObjectMapper();
    }

    @Test
    void lookup_Returns200_400_404_429And502ViaGlobalExceptionHandler() throws Exception {
        UUID vocabId = UUID.randomUUID();
        VocabularyLookupResponse foundDto = new VocabularyLookupResponse(
                vocabId, "story", "story", null, "câu chuyện", "IMPORT_JSON", true,
                "groq:openai/gpt-oss-120b", null, List.of("stories"), List.of(), List.of(), List.of(), List.of(), List.of(), null);

        when(lookupService.lookup(eq("story"), isNull(), nullable(User.class)))
                .thenReturn(foundDto);

        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "story"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.word").value("story"))
                .andExpect(jsonPath("$.result.aiCurated").value(true));

        when(lookupService.lookup(eq("bad/word"), isNull(), nullable(User.class)))
                .thenThrow(new ParroTalkException("Từ tra cứu không hợp lệ", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST));

        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "bad/word"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        when(lookupService.lookup(eq("stroy"), isNull(), nullable(User.class)))
                .thenThrow(new VocabularyNotFoundException("stroy", List.of("story"), "Không tìm thấy từ trong từ điển."));

        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "stroy"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("VOCABULARY_NOT_FOUND"))
                .andExpect(jsonPath("$.result.word").value("stroy"))
                .andExpect(jsonPath("$.result.suggestions[0]").value("story"));

        when(lookupService.lookup(eq("ephemeral"), isNull(), nullable(User.class)))
                .thenThrow(new RateLimitExceededException(42L, "Too many lookups"));

        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "ephemeral"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.result.retryAfterSeconds").value(42));

        when(lookupService.lookup(eq("crawlerfail"), isNull(), nullable(User.class)))
                .thenThrow(new ParroTalkException("Crawler error", "LOOKUP_ERROR", HttpStatus.BAD_GATEWAY));

        mockMvc.perform(get("/api/vocabulary/lookup").param("word", "crawlerfail"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.errorCode").value("LOOKUP_ERROR"));
    }

    @Test
    void lookupStream_DelegatesToStreamServiceAndReturnsEventStream() throws Exception {
        SseEmitter emitter = new SseEmitter();
        emitter.complete();
        when(lookupStreamService.streamLookup(eq("story"), isNull(), nullable(User.class))).thenReturn(emitter);

        mockMvc.perform(get("/api/vocabulary/lookup/stream").param("word", "story"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));

        verify(lookupStreamService).streamLookup(eq("story"), isNull(), nullable(User.class));
    }

    @Test
    void saveVocabulary_Returns200WithSavedItem() throws Exception {
        UUID vocabId = UUID.randomUUID();
        UUID senseId = UUID.randomUUID();
        UUID listId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();

        VocabularyListItemDto itemDto = new VocabularyListItemDto(
                itemId, vocabId, "mitigate", "mitigate", "giảm nhẹ", "OXFORD_CRAWLER",
                "LOOKUP_CURATED", "COMPLETED", null, null,
                List.of(senseId), List.of(), List.of(), List.of(), List.of(), List.of(),
                "NEW", 0, 0);

        when(lookupService.saveLookedUpVocabulary(any(), any(SaveLookupVocabularyRequest.class)))
                .thenReturn(new SaveLookupVocabularyResponse(listId, "Từ vựng của tôi", true, false, 1, itemDto));

        SaveLookupVocabularyRequest req = new SaveLookupVocabularyRequest(
                vocabId, null, null, List.of(senseId), List.of(), List.of(), null);

        mockMvc.perform(post("/api/vocabulary/lookup/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.listTitle").value("Từ vựng của tôi"))
                .andExpect(jsonPath("$.result.createdNewList").value(true))
                .andExpect(jsonPath("$.result.updatedExistingItem").value(false))
                .andExpect(jsonPath("$.result.selectedCount").value(1));
    }
}
