package com.parrotalk.backend.controller;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingCategoryCountDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupRequestDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupResponseDto;
import com.parrotalk.backend.dto.reading.ReadingExplainQuestionRequestDto;
import com.parrotalk.backend.dto.reading.ReadingParseAnswersRequestDto;
import com.parrotalk.backend.dto.reading.ReadingPasteUploadRequestDto;
import com.parrotalk.backend.dto.reading.ReadingSessionResponseDto;
import com.parrotalk.backend.dto.reading.ReadingSessionSaveRequestDto;
import com.parrotalk.backend.dto.reading.ReadingSessionSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingStartSessionRequestDto;
import com.parrotalk.backend.dto.reading.ReadingStructureVerificationDto;
import com.parrotalk.backend.dto.reading.ReadingTestDetailDto;
import com.parrotalk.backend.dto.reading.ReadingTestListRequestDto;
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingTestUpdateRequestDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.reading.ReadingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * REST Controller for IELTS Reading practice, AI-powered test upload/separation,
 * session auto-save, grading, and contextual dictionary lookup.
 *
 * @author MinhTuMTN
 */
@RestController
@Validated
@RequestMapping("/api/reading")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class ReadingController {

    /** Core reading service handling test management, AI parsing, and sessions */
    private final ReadingService readingService;

    /**
     * Lists public reading tests with optional filtering and pagination.
     *
     * @param request query filter and pagination parameters
     * @return paginated list of public reading test summaries
     */
    @GetMapping("/tests")
    public ResponseEntity<ApiResponse<PageResponse<ReadingTestSummaryDto>>> listPublicTests(
            @Valid @ModelAttribute ReadingTestListRequestDto request) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingTestSummaryDto>>builder()
                .result(readingService.listPublicTests(request))
                .build());
    }

    /**
     * Lists distinct categories of public reading tests with test counts,
     * optionally filtered by IELTS module type.
     *
     * @param testType optional IELTS module filter
     * @return ordered list of category summaries with counts
     */
    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<ReadingCategoryCountDto>>> listPublicCategories(
            @RequestParam(required = false) ReadingTestType testType) {
        return ResponseEntity.ok(ApiResponse.<List<ReadingCategoryCountDto>>builder()
                .result(readingService.listPublicCategories(testType))
                .build());
    }

    /**
     * Lists reading tests owned by the authenticated user.
     *
     * @param page zero-based page index
     * @param size page size
     * @param user authenticated user
     * @return paginated list of user-owned reading test summaries
     */
    @GetMapping("/my-tests")
    public ResponseEntity<ApiResponse<PageResponse<ReadingTestSummaryDto>>> listMyTests(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "12") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingTestSummaryDto>>builder()
                .result(readingService.listMyTests(user, page, size))
                .build());
    }

    /**
     * Uploads a PDF, DOCX, or TXT file and parses it into a structured reading test.
     *
     * @param file         uploaded reading test document
     * @param title        optional custom title
     * @param testType     optional IELTS module type
     * @param rawAnswerKey optional raw answer key text
     * @param user         authenticated user
     * @return spoiler-free structure verification summary
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadFile(
            @RequestParam MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) ReadingTestType testType,
            @RequestParam(required = false) String rawAnswerKey,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.uploadFile(file, title, testType, rawAnswerKey, user))
                .build());
    }

    /**
     * Parses pasted raw text into a structured reading test.
     *
     * @param request pasted text upload payload
     * @param user    authenticated user
     * @return spoiler-free structure verification summary
     */
    @PostMapping("/upload-text")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadText(
            @Valid @RequestBody ReadingPasteUploadRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.uploadPastedText(request, user))
                .build());
    }

    /**
     * Retrieves the spoiler-free structure verification summary for a reading test.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return structure verification summary
     */
    @GetMapping("/tests/{testId}/verification")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> getVerificationSummary(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.getVerificationSummary(testId, user))
                .build());
    }

    /**
     * Retrieves full reading test details, optionally including the answer key for owners/admins.
     *
     * @param testId         reading test ID
     * @param includeAnswers whether to include the answer key (owner/admin only)
     * @param user           authenticated user
     * @return detailed reading test DTO
     */
    @GetMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingTestDetailDto>> getTestDetail(
            @PathVariable UUID testId,
            @RequestParam(defaultValue = "false") boolean includeAnswers,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingTestDetailDto>builder()
                .result(readingService.getTestDetail(testId, user, includeAnswers))
                .build());
    }

    /**
     * Updates a user-owned reading test's passages, question groups, or answer key.
     *
     * @param testId  reading test ID
     * @param request updated test payload
     * @param user    authenticated user
     * @return updated structure verification summary
     */
    @PutMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> updateTest(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingTestUpdateRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.updateTest(testId, request, user))
                .build());
    }

    /**
     * Marks a pending reading test as ready after user review.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return updated structure verification summary
     */
    @PostMapping("/tests/{testId}/confirm")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> confirmTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.confirmTest(testId, user))
                .build());
    }

    /**
     * Soft-deletes a user-owned reading test and its associated sessions.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return empty success response
     */
    @DeleteMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<Void>> deleteTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        readingService.deleteTest(testId, user);
        return ResponseEntity.ok(ApiResponse.<Void>builder().message("Deleted reading test.").build());
    }

    /**
     * Parses raw answer key text and attaches it to an existing reading test.
     *
     * @param testId  reading test ID
     * @param request raw answer key text payload
     * @param user    authenticated user
     * @return updated structure verification summary
     */
    @PostMapping("/tests/{testId}/parse-answers")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> parseAnswers(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingParseAnswersRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.parseAndAttachAnswers(testId, request, user))
                .build());
    }

    /**
     * Generates an AI answer key with evidence quotes for a reading test.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return updated structure verification summary
     */
    @PostMapping("/tests/{testId}/generate-answers")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> generateAnswers(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.generateAnswersWithAi(testId, user))
                .build());
    }

    /**
     * Generates or retrieves an AI explanation and passage evidence for a specific question.
     *
     * @param testId  reading test ID
     * @param request request containing the target question number
     * @param user    authenticated user
     * @return answer specification enriched with Vietnamese explanation and evidence
     */
    @PostMapping("/tests/{testId}/explain-question")
    public ResponseEntity<ApiResponse<ReadingAnswerSpecDto>> explainQuestion(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingExplainQuestionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingAnswerSpecDto>builder()
                .result(readingService.explainQuestion(testId, request.getQuestionNumber(), user))
                .build());
    }

    /**
     * Looks up the contextual Vietnamese meaning and IELTS paraphrase of a selected phrase.
     *
     * @param request lookup request containing selection and context sentence
     * @param user    authenticated user
     * @return contextual lookup response
     */
    @PostMapping("/contextual-lookup")
    public ResponseEntity<ApiResponse<ReadingContextualLookupResponseDto>> contextualLookup(
            @Valid @RequestBody ReadingContextualLookupRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingContextualLookupResponseDto>builder()
                .result(readingService.contextualLookup(request, user))
                .build());
    }

    /**
     * Starts a new reading practice or exam session.
     *
     * @param request session configuration payload
     * @param user    authenticated user
     * @return initialized reading session response
     */
    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> startSession(
            @Valid @RequestBody ReadingStartSessionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.startSession(request, user))
                .build());
    }

    /**
     * Lists paginated reading sessions belonging to the authenticated user.
     *
     * @param page zero-based page index
     * @param size page size
     * @param user authenticated user
     * @return paginated list of session summaries
     */
    @GetMapping("/sessions")
    public ResponseEntity<ApiResponse<PageResponse<ReadingSessionSummaryDto>>> listMySessions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingSessionSummaryDto>>builder()
                .result(readingService.listMySessions(user, page, size))
                .build());
    }

    /**
     * Lists all active in-progress reading sessions for the authenticated user.
     *
     * @param user authenticated user
     * @return list of active session summaries
     */
    @GetMapping("/sessions/active")
    public ResponseEntity<ApiResponse<List<ReadingSessionSummaryDto>>> listActiveSessions(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<List<ReadingSessionSummaryDto>>builder()
                .result(readingService.listActiveSessions(user))
                .build());
    }

    /**
     * Retrieves the active in-progress reading session for a specific test, if one exists.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return active session summary, or {@code null} result when none exists
     */
    @GetMapping("/tests/{testId}/active-session")
    public ResponseEntity<ApiResponse<ReadingSessionSummaryDto>> getActiveSessionForTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionSummaryDto>builder()
                .result(readingService.getActiveSessionForTest(testId, user))
                .build());
    }

    /**
     * Retrieves an existing reading session by ID.
     *
     * @param sessionId reading session ID
     * @param user      authenticated user
     * @return reading session response
     */
    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> getSession(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.getSession(sessionId, user))
                .build());
    }

    /**
     * Auto-saves answers, highlights, review flags, and elapsed time for an in-progress session.
     *
     * @param sessionId reading session ID
     * @param request   partial progress save payload
     * @param user      authenticated user
     * @return updated reading session response
     */
    @PatchMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> saveSessionProgress(
            @PathVariable UUID sessionId,
            @Valid @RequestBody ReadingSessionSaveRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.saveSessionProgress(sessionId, request, user))
                .build());
    }

    /**
     * Submits an in-progress reading session, grades answers, and computes band scores.
     *
     * @param sessionId  reading session ID
     * @param finalState optional final answers and state snapshot
     * @param user       authenticated user
     * @return graded reading session response
     */
    @PostMapping("/sessions/{sessionId}/submit")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> submitSession(
            @PathVariable UUID sessionId,
            @RequestBody(required = false) ReadingSessionSaveRequestDto finalState,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.submitSession(sessionId, finalState, user))
                .build());
    }
}
