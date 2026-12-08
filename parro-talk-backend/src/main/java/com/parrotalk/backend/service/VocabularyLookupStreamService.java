package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.VocabularyLookupStreamConstants;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.exception.VocabularyNotFoundException;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Coordinates asynchronous Server-Sent Events (SSE) streaming for vocabulary lookup requests.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyLookupStreamService {

    /** Core vocabulary lookup service */
    private final VocabularyLookupService lookupService;

    /** Primary application task executor for asynchronous lookup streams */
    private final Executor taskExecutor;

    /**
     * Initiates an asynchronous vocabulary lookup and streams progress/result events via {@link SseEmitter}.
     *
     * @param word   raw word to look up
     * @param listId optional target vocabulary list ID
     * @param user   authenticated user performing the lookup
     * @return configured {@link SseEmitter} streaming lookup events
     */
    public SseEmitter streamLookup(String word, @Nullable UUID listId, User user) {
        SseEmitter emitter = new SseEmitter(VocabularyLookupStreamConstants.SSE_TIMEOUT_MS);
        AtomicBoolean completed = new AtomicBoolean(false);

        emitter.onCompletion(() -> completed.set(true));
        emitter.onTimeout(() -> completeEmitter(emitter, completed));
        emitter.onError(ex -> {
            completed.set(true);
            log.debug("SSE vocabulary lookup stream error callback for '{}': {}",
                    word, ex != null ? ex.getMessage() : "unknown");
        });

        try {
            taskExecutor.execute(() -> executeStream(emitter, completed, word, listId, user));
        } catch (RejectedExecutionException ex) {
            log.warn("Vocabulary lookup stream task rejected for '{}': {}", word, ex.getMessage());
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_ERROR,
                    Map.of(VocabularyLookupStreamConstants.KEY_MESSAGE, ErrorCode.VOCABULARY_LOOKUP_BUSY.getMessage()));
            completeEmitter(emitter, completed);
        }

        return emitter;
    }

    /**
     * Executes the lookup workflow on a background thread and emits terminal SSE events.
     *
     * @param emitter   active SSE emitter
     * @param completed completion flag guarding duplicate emission/completion
     * @param word      raw word to look up
     * @param listId    optional target vocabulary list ID
     * @param user      authenticated user performing the lookup
     */
    private void executeStream(
            SseEmitter emitter,
            AtomicBoolean completed,
            String word,
            @Nullable UUID listId,
            User user) {
        try (var ignored = com.parrotalk.backend.ai.AiUsageContext.open(
                user != null ? user.getId() : null,
                com.parrotalk.backend.ai.AiFeature.VOCABULARY_LOOKUP_CURATION)) {
            VocabularyLookupResponse response = lookupService.lookup(
                    word,
                    listId,
                    user,
                    event -> sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_PROGRESS, event));
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_RESULT, response);
        } catch (VocabularyNotFoundException ex) {
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_NOT_FOUND, Map.of(
                    VocabularyLookupStreamConstants.KEY_WORD, StringUtils.defaultString(word),
                    VocabularyLookupStreamConstants.KEY_SUGGESTIONS, ex.getSuggestions(),
                    VocabularyLookupStreamConstants.KEY_MESSAGE,
                    StringUtils.defaultIfBlank(ex.getMessage(), ErrorCode.VOCABULARY_NOT_FOUND.getMessage())));
        } catch (RateLimitExceededException ex) {
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_RATE_LIMITED, Map.of(
                    VocabularyLookupStreamConstants.KEY_RETRY_AFTER_SECONDS, ex.getRetryAfterSeconds(),
                    VocabularyLookupStreamConstants.KEY_MESSAGE,
                    StringUtils.defaultIfBlank(ex.getMessage(), ErrorCode.RATE_LIMIT_EXCEEDED.getMessage())));
        } catch (ParroTalkException ex) {
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_ERROR, Map.of(
                    VocabularyLookupStreamConstants.KEY_MESSAGE,
                    StringUtils.defaultIfBlank(ex.getMessage(), ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage())));
        } catch (Exception ex) {
            log.warn("SSE vocabulary lookup stream error for '{}': {}", word, ex.getMessage(), ex);
            sendEvent(emitter, completed, VocabularyLookupStreamConstants.EVENT_ERROR,
                    Map.of(VocabularyLookupStreamConstants.KEY_MESSAGE, ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage()));
        } finally {
            completeEmitter(emitter, completed);
        }
    }

    /**
     * Sends a named SSE event if the stream has not already completed.
     *
     * @param emitter   active SSE emitter
     * @param completed completion guard flag
     * @param eventName SSE event name
     * @param data      event payload
     */
    private void sendEvent(SseEmitter emitter, AtomicBoolean completed, String eventName, Object data) {
        if (completed.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (IOException | IllegalStateException e) {
            completed.set(true);
            log.debug("Failed to emit SSE event '{}': {}", eventName, e.getMessage());
        }
    }

    /**
     * Completes the SSE emitter idempotently.
     *
     * @param emitter   active SSE emitter
     * @param completed completion guard flag
     */
    private static void completeEmitter(SseEmitter emitter, AtomicBoolean completed) {
        if (completed.compareAndSet(false, true)) {
            try {
                emitter.complete();
            } catch (IllegalStateException ignored) {
            }
        }
    }
}
