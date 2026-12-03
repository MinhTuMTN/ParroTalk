package com.parrotalk.backend.controller;

import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyRequest;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyResponse;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.VocabularyLookupService;
import com.parrotalk.backend.service.VocabularyLookupStreamService;
import com.parrotalk.backend.util.WordNormalizer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * REST controller for interactive vocabulary lookup (SSE streaming and synchronous fallback)
 * and saving looked-up words to user vocabulary lists.
 *
 * @author MinhTuMTN
 */
@RestController
@RequestMapping("/api/vocabulary/lookup")
@RequiredArgsConstructor
@Validated
@PreAuthorize("isAuthenticated()")
public class VocabularyLookupController {

    /** Regex rejecting control characters and path separators */
    private static final String WORD_PATTERN = "^[^\\x00-\\x1f\\x7f/\\\\]+$";

    /** Vocabulary lookup service */
    private final VocabularyLookupService lookupService;

    /** Vocabulary lookup stream service */
    private final VocabularyLookupStreamService lookupStreamService;

    /**
     * Stream vocabulary lookup progress and result via SSE for interactive UI feedback.
     *
     * @param word   the word to look up
     * @param listId optional target vocabulary list ID
     * @param user   the authenticated user
     * @return the SSE emitter streaming lookup events
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter lookupStream(
            @RequestParam
            @NotBlank(message = "Lookup word must not be blank.")
            @Size(max = WordNormalizer.MAX_WORD_LENGTH, message = "Lookup word must not exceed 100 characters.")
            @Pattern(regexp = WORD_PATTERN, message = "Lookup word must not contain control characters, '/' or '\\\\'.")
            String word,
            @RequestParam(required = false) UUID listId,
            @AuthenticationPrincipal User user) {
        return lookupStreamService.streamLookup(word, listId, user);
    }

    /**
     * Look up vocabulary details synchronously as a standard JSON REST endpoint.
     *
     * @param word   the word to look up
     * @param listId optional target vocabulary list ID
     * @param user   the authenticated user
     * @return the vocabulary lookup response wrapped in {@link ApiResponse}
     */
    @GetMapping
    public ResponseEntity<ApiResponse<VocabularyLookupResponse>> lookup(
            @RequestParam
            @NotBlank(message = "Lookup word must not be blank.")
            @Size(max = WordNormalizer.MAX_WORD_LENGTH, message = "Lookup word must not exceed 100 characters.")
            @Pattern(regexp = WORD_PATTERN, message = "Lookup word must not contain control characters, '/' or '\\\\'.")
            String word,
            @RequestParam(required = false) UUID listId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<VocabularyLookupResponse>builder()
                .result(lookupService.lookup(word, listId, user))
                .build());
    }

    /**
     * Save a looked-up vocabulary item to a user's vocabulary list.
     *
     * @param user    the authenticated user
     * @param request the save vocabulary request payload
     * @return the saved vocabulary item response wrapped in {@link ApiResponse}
     */
    @PostMapping("/save")
    public ResponseEntity<ApiResponse<SaveLookupVocabularyResponse>> saveVocabulary(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody SaveLookupVocabularyRequest request) {
        return ResponseEntity.ok(ApiResponse.<SaveLookupVocabularyResponse>builder()
                .result(lookupService.saveLookedUpVocabulary(user, request))
                .build());
    }
}
