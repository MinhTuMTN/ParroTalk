package com.parrotalk.backend.controller;

import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.vocablist.AddVocabularyListItemRequest;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionRequest;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionResponse;
import com.parrotalk.backend.dto.vocablist.CreateVocabularyListRequest;
import com.parrotalk.backend.dto.vocablist.CustomListGenerationStatusDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeQuestionDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeSessionDto;
import com.parrotalk.backend.dto.vocablist.GenerateMoreQuestionsRequest;
import com.parrotalk.backend.dto.vocablist.ShareVocabularyListRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerResponse;
import com.parrotalk.backend.dto.vocablist.UpdateVocabularyListItemSelectionsRequest;
import com.parrotalk.backend.dto.vocablist.VocabularyListDetailDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListSummaryDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.CustomListPracticeService;
import com.parrotalk.backend.service.CustomVocabularyListService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for managing user custom vocabulary lists, item selections, sharing, cloning,
 * AI question generation, and hybrid SM-2 practice sessions.
 *
 * @author MinhTuMTN
 */
@RestController
@RequestMapping("/api/vocabulary/lists")
@RequiredArgsConstructor
@Validated
@PreAuthorize("isAuthenticated()")
public class CustomVocabularyListController {

    /** Custom vocabulary list service */
    private final CustomVocabularyListService listService;

    /** Hybrid SRS practice service */
    private final CustomListPracticeService practiceService;

    /**
     * Creates a new custom vocabulary list for the authenticated user.
     *
     * @param user    authenticated user
     * @param request list creation payload
     * @return created list summary wrapped in {@link ApiResponse}
     */
    @PostMapping
    public ResponseEntity<ApiResponse<VocabularyListSummaryDto>> createList(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody CreateVocabularyListRequest request) {
        return ResponseEntity.ok(ApiResponse.<VocabularyListSummaryDto>builder()
                .result(listService.createList(user, request))
                .build());
    }

    /**
     * Retrieves lists owned by or shared with the authenticated user.
     *
     * @param user authenticated user
     * @return map containing {@code myLists} and {@code sharedWithMe}
     */
    @GetMapping
    public ResponseEntity<ApiResponse<Map<String, List<VocabularyListSummaryDto>>>> getLists(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<Map<String, List<VocabularyListSummaryDto>>>builder()
                .result(listService.getMyAndSharedLists(user))
                .build());
    }

    /**
     * Searches dictionary words matching the given prefix for adding to a custom list.
     *
     * @param query search prefix
     * @return matching vocabulary item DTOs
     */
    @GetMapping("/search-words")
    public ResponseEntity<ApiResponse<List<VocabularyListItemDto>>> searchWords(
            @RequestParam("q") String query) {
        return ResponseEntity.ok(ApiResponse.<List<VocabularyListItemDto>>builder()
                .result(listService.searchWords(query))
                .build());
    }

    /**
     * Retrieves detailed information for an accessible vocabulary list.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @return detailed vocabulary list DTO
     */
    @GetMapping("/{listId}")
    public ResponseEntity<ApiResponse<VocabularyListDetailDto>> getListDetail(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken) {
        return ResponseEntity.ok(ApiResponse.<VocabularyListDetailDto>builder()
                .result(listService.getListDetail(user, listId, shareToken))
                .build());
    }

    /**
     * Adds one or more words to an owned vocabulary list.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request words addition payload
     * @return added or updated list item DTOs
     */
    @PostMapping("/{listId}/items")
    public ResponseEntity<ApiResponse<List<VocabularyListItemDto>>> addWords(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @Valid @RequestBody AddVocabularyListItemRequest request) {
        return ResponseEntity.ok(ApiResponse.<List<VocabularyListItemDto>>builder()
                .result(listService.addWordsToList(user, listId, request))
                .build());
    }

    /**
     * Updates selected senses, idioms, phrasal verbs, and notes for a list item via PUT.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param itemId  item UUID
     * @param request selection update payload
     * @return updated list item DTO
     */
    @PutMapping("/{listId}/items/{itemId}/selections")
    public ResponseEntity<ApiResponse<VocabularyListItemDto>> updateItemSelections(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @PathVariable UUID itemId,
            @RequestBody UpdateVocabularyListItemSelectionsRequest request) {
        return ResponseEntity.ok(ApiResponse.<VocabularyListItemDto>builder()
                .result(listService.updateItemSelections(user, listId, itemId, request))
                .build());
    }

    /**
     * Updates selected senses, idioms, phrasal verbs, and notes for a list item via PATCH.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param itemId  item UUID
     * @param request selection update payload
     * @return updated list item DTO
     */
    @PatchMapping("/{listId}/items/{itemId}")
    public ResponseEntity<ApiResponse<VocabularyListItemDto>> patchItemSelections(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @PathVariable UUID itemId,
            @RequestBody UpdateVocabularyListItemSelectionsRequest request) {
        return ResponseEntity.ok(ApiResponse.<VocabularyListItemDto>builder()
                .result(listService.updateItemSelections(user, listId, itemId, request))
                .build());
    }

    /**
     * Deletes an item from an owned vocabulary list.
     *
     * @param user   authenticated owner
     * @param listId list UUID
     * @param itemId item UUID
     * @return empty success response
     */
    @DeleteMapping("/{listId}/items/{itemId}")
    public ResponseEntity<ApiResponse<Void>> deleteItem(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @PathVariable UUID itemId) {
        listService.deleteListItem(user, listId, itemId);
        return ResponseEntity.ok(ApiResponse.<Void>builder().build());
    }

    /**
     * Shares a vocabulary list via shareable link or direct user invitation.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request share options payload
     * @return sharing metadata map
     */
    @PostMapping("/{listId}/share")
    public ResponseEntity<ApiResponse<Map<String, Object>>> shareList(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestBody ShareVocabularyListRequest request) {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .result(listService.shareList(user, listId, request))
                .build());
    }

    /**
     * Clones an accessible vocabulary list into a private list owned by the caller.
     *
     * @param user       authenticated user
     * @param listId     source list UUID
     * @param shareToken optional share token
     * @return cloned list detail DTO
     */
    @PostMapping("/{listId}/clone")
    public ResponseEntity<ApiResponse<VocabularyListDetailDto>> cloneList(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken) {
        return ResponseEntity.ok(ApiResponse.<VocabularyListDetailDto>builder()
                .result(listService.cloneList(user, listId, shareToken))
                .build());
    }

    /**
     * Marks a list finalized and triggers asynchronous batch AI question generation.
     *
     * @param user   authenticated owner
     * @param listId list UUID
     * @return async generation status map
     */
    @PostMapping({ "/{listId}/finalize", "/{listId}/generate-questions" })
    public ResponseEntity<ApiResponse<Map<String, Object>>> finalizeList(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId) {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .result(listService.finalizeAndGenerateQuestions(user, listId))
                .build());
    }

    /**
     * Retrieves live AI question generation job status, coverage, cooldown, and daily user quota.
     */
    @GetMapping("/{listId}/generation-status")
    public ResponseEntity<ApiResponse<CustomListGenerationStatusDto>> getGenerationStatus(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken) {
        return ResponseEntity.ok(ApiResponse.<CustomListGenerationStatusDto>builder()
                .result(listService.getGenerationStatus(user, listId, shareToken))
                .build());
    }

    /**
     * Synchronously generates additional AI practice questions for a list or specific target item.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request generation parameters
     * @return generation result summary map
     */
    @PostMapping("/{listId}/generate-more-questions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> generateMoreQuestions(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestBody GenerateMoreQuestionsRequest request) {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .result(listService.generateMoreQuestions(user, listId, request))
                .build());
    }

    /**
     * Legacy alias returning only the generated question count integer.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request generation parameters
     * @return count of generated questions
     */
    @PostMapping("/{listId}/generate-more")
    public ResponseEntity<ApiResponse<Integer>> generateMoreAlias(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestBody GenerateMoreQuestionsRequest request) {
        Map<String, Object> result = listService.generateMoreQuestions(user, listId, request);
        int generated = (result.get("generatedCount") instanceof Number n) ? n.intValue() : 0;
        return ResponseEntity.ok(ApiResponse.<Integer>builder()
                .result(generated)
                .build());
    }

    /**
     * Builds a hybrid SM-2 prioritized practice session combining 0-AI deterministic modes and AI questions.
     */
    @GetMapping("/{listId}/practice/session")
    public ResponseEntity<ApiResponse<CustomListPracticeSessionDto>> getPracticeSession(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken,
            @RequestParam(defaultValue = "SMART_MIX") String mode,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "false") boolean dueOnly,
            @RequestParam(defaultValue = "15") int limit) {
        return ResponseEntity.ok(ApiResponse.<CustomListPracticeSessionDto>builder()
                .result(practiceService.buildPracticeSession(user, listId, shareToken, mode, category, dueOnly, limit))
                .build());
    }

    /**
     * Retrieves practice questions for a list, optionally filtered by category.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @param category   optional category filter
     * @param limit      maximum number of questions
     * @return randomized practice question DTOs
     */
    @GetMapping("/{listId}/practice/questions")
    public ResponseEntity<ApiResponse<List<CustomListPracticeQuestionDto>>> getPracticeQuestions(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(ApiResponse.<List<CustomListPracticeQuestionDto>>builder()
                .result(listService.getPracticeQuestions(user, listId, shareToken, category, limit))
                .build());
    }

    /**
     * Retrieves multiple-choice practice questions for a list without category filtering.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @param limit      maximum number of questions
     * @return randomized practice question DTOs
     */
    @GetMapping("/{listId}/practice/multiple-choice")
    public ResponseEntity<ApiResponse<List<CustomListPracticeQuestionDto>>> getPracticeQuestionsMcq(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(ApiResponse.<List<CustomListPracticeQuestionDto>>builder()
                .result(listService.getPracticeQuestions(user, listId, shareToken, null, limit))
                .build());
    }

    /**
     * Grades a learner's answer submission on the server and updates SM-2 SRS progress.
     *
     * @param user       authenticated learner
     * @param listId     list UUID
     * @param shareToken optional share token
     * @param request    answer submission payload
     * @return graded answer feedback and updated SM-2 progress
     */
    @PostMapping("/{listId}/practice/answer")
    public ResponseEntity<ApiResponse<SubmitCustomListAnswerResponse>> recordAnswer(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken,
            @RequestBody SubmitCustomListAnswerRequest request) {
        return ResponseEntity.ok(ApiResponse.<SubmitCustomListAnswerResponse>builder()
                .result(listService.recordAnswerProgress(user, listId, shareToken, request))
                .build());
    }

    /**
     * Marks a custom list practice session completed and records daily study streak activity.
     */
    @PostMapping("/{listId}/practice/complete")
    public ResponseEntity<ApiResponse<CompleteCustomListSessionResponse>> completePracticeSession(
            @AuthenticationPrincipal User user,
            @PathVariable UUID listId,
            @RequestParam(required = false) String shareToken,
            @RequestBody CompleteCustomListSessionRequest request) {
        return ResponseEntity.ok(ApiResponse.<CompleteCustomListSessionResponse>builder()
                .result(practiceService.completePracticeSession(user, listId, shareToken, request))
                .build());
    }
}
