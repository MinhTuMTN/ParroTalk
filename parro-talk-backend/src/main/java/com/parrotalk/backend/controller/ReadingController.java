package com.parrotalk.backend.controller;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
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
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingTestUpdateRequestDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.reading.ReadingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * REST Controller for IELTS Reading practice, AI-powered test upload/separation,
 * session auto-save, grading, and contextual dictionary lookup.
 */
@RestController
@RequestMapping("/api/reading")
@RequiredArgsConstructor
public class ReadingController {

    private final ReadingService readingService;

    @GetMapping("/tests")
    public ResponseEntity<ApiResponse<PageResponse<ReadingTestSummaryDto>>> listPublicTests(
            @RequestParam(required = false) ReadingTestType testType,
            @RequestParam(required = false) Integer passageCount,
            @RequestParam(required = false) String questionType,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingTestSummaryDto>>builder()
                .result(readingService.listPublicTests(testType, passageCount, questionType, search, page, size, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/my-tests")
    public ResponseEntity<ApiResponse<PageResponse<ReadingTestSummaryDto>>> listMyTests(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingTestSummaryDto>>builder()
                .result(readingService.listMyTests(user, page, size))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) ReadingTestType testType,
            @RequestParam(required = false) String rawAnswerKey,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.uploadFile(file, title, testType, rawAnswerKey, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/upload-text")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadText(
            @Valid @RequestBody ReadingPasteUploadRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.uploadPastedText(request, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/tests/{testId}/verification")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> getVerificationSummary(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.getVerificationSummary(testId, user))
                .build());
    }

    @GetMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingTestDetailDto>> getTestDetail(
            @PathVariable UUID testId,
            @RequestParam(defaultValue = "false") boolean includeAnswers,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingTestDetailDto>builder()
                .result(readingService.getTestDetail(testId, user, includeAnswers))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> updateTest(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingTestUpdateRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.updateTest(testId, request, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tests/{testId}/confirm")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> confirmTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.confirmTest(testId, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<Void>> deleteTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        readingService.deleteTest(testId, user);
        return ResponseEntity.ok(ApiResponse.<Void>builder().message("Deleted reading test.").build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tests/{testId}/parse-answers")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> parseAnswers(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingParseAnswersRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.parseAndAttachAnswers(testId, request, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tests/{testId}/generate-answers")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> generateAnswers(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingStructureVerificationDto>builder()
                .result(readingService.generateAnswersWithAi(testId, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tests/{testId}/explain-question")
    public ResponseEntity<ApiResponse<ReadingAnswerSpecDto>> explainQuestion(
            @PathVariable UUID testId,
            @Valid @RequestBody ReadingExplainQuestionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingAnswerSpecDto>builder()
                .result(readingService.explainQuestion(testId, request.getQuestionNumber(), user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/contextual-lookup")
    public ResponseEntity<ApiResponse<ReadingContextualLookupResponseDto>> contextualLookup(
            @Valid @RequestBody ReadingContextualLookupRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingContextualLookupResponseDto>builder()
                .result(readingService.contextualLookup(request, user))
                .build());
    }

    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> startSession(
            @Valid @RequestBody ReadingStartSessionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.startSession(request, user))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/sessions")
    public ResponseEntity<ApiResponse<PageResponse<ReadingSessionSummaryDto>>> listMySessions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReadingSessionSummaryDto>>builder()
                .result(readingService.listMySessions(user, page, size))
                .build());
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/sessions/active")
    public ResponseEntity<ApiResponse<List<ReadingSessionSummaryDto>>> listActiveSessions(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<List<ReadingSessionSummaryDto>>builder()
                .result(readingService.listActiveSessions(user))
                .build());
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> getSession(
            @PathVariable UUID sessionId,
            @RequestHeader(value = "X-Reading-Guest-Token", required = false) String guestToken,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.getSession(sessionId, user, guestToken))
                .build());
    }

    @PatchMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> saveSessionProgress(
            @PathVariable UUID sessionId,
            @Valid @RequestBody ReadingSessionSaveRequestDto request,
            @RequestHeader(value = "X-Reading-Guest-Token", required = false) String guestToken,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.saveSessionProgress(sessionId, request, user, guestToken))
                .build());
    }

    @PostMapping("/sessions/{sessionId}/submit")
    public ResponseEntity<ApiResponse<ReadingSessionResponseDto>> submitSession(
            @PathVariable UUID sessionId,
            @RequestBody(required = false) ReadingSessionSaveRequestDto finalState,
            @RequestHeader(value = "X-Reading-Guest-Token", required = false) String guestToken,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ReadingSessionResponseDto>builder()
                .result(readingService.submitSession(sessionId, finalState, user, guestToken))
                .build());
    }
}
