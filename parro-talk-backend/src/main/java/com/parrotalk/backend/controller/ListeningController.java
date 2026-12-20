package com.parrotalk.backend.controller;

import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningCategoryCountDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupRequestDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupResponseDto;
import com.parrotalk.backend.dto.listening.ListeningDiagramAssetDto;
import com.parrotalk.backend.dto.listening.ListeningExplainQuestionRequestDto;
import com.parrotalk.backend.dto.listening.ListeningParseAnswersRequestDto;
import com.parrotalk.backend.dto.listening.ListeningPasteUploadRequestDto;
import com.parrotalk.backend.dto.listening.ListeningSessionResponseDto;
import com.parrotalk.backend.dto.listening.ListeningSessionSaveRequestDto;
import com.parrotalk.backend.dto.listening.ListeningSessionSummaryDto;
import com.parrotalk.backend.dto.listening.ListeningStartSessionRequestDto;
import com.parrotalk.backend.dto.listening.ListeningStructureVerificationDto;
import com.parrotalk.backend.dto.listening.ListeningTestDetailDto;
import com.parrotalk.backend.dto.listening.ListeningTestListRequestDto;
import com.parrotalk.backend.dto.listening.ListeningTestSummaryDto;
import com.parrotalk.backend.dto.listening.ListeningTestUpdateRequestDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.listening.ListeningService;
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
 * REST Controller for IDP/Inspera-style IELTS Listening practice, audio/question upload,
 * async transcription, grading, and contextual dictionary lookup.
 *
 * @author MinhTuMTN
 */
@RestController
@Validated
@RequestMapping("/api/listening")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class ListeningController {

    private final ListeningService listeningService;

    @GetMapping("/tests")
    public ResponseEntity<ApiResponse<PageResponse<ListeningTestSummaryDto>>> listPublicTests(
            @Valid @ModelAttribute ListeningTestListRequestDto request) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ListeningTestSummaryDto>>builder()
                .result(listeningService.listPublicTests(request))
                .build());
    }

    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<ListeningCategoryCountDto>>> listPublicCategories() {
        return ResponseEntity.ok(ApiResponse.<List<ListeningCategoryCountDto>>builder()
                .result(listeningService.listPublicCategories())
                .build());
    }

    @GetMapping("/my-tests")
    public ResponseEntity<ApiResponse<PageResponse<ListeningTestSummaryDto>>> listMyTests(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "12") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ListeningTestSummaryDto>>builder()
                .result(listeningService.listMyTests(user, page, size))
                .build());
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> uploadFiles(
            @RequestParam(required = false) MultipartFile questionFile,
            @RequestParam(required = false) String rawQuestionText,
            @RequestParam(required = false) MultipartFile combinedAudioFile,
            @RequestParam(required = false) String audioUrl,
            @RequestParam(required = false) List<MultipartFile> partAudioFiles,
            @RequestParam(required = false) List<Integer> partAudioIndices,
            @RequestParam(required = false) List<String> partAudioUrls,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) ListeningAudioMode audioMode,
            @RequestParam(required = false) Integer audioDurationSeconds,
            @RequestParam(required = false) String rawTranscript,
            @RequestParam(required = false) String rawAnswerKey,
            @RequestParam(defaultValue = "false") boolean autoTranscribe,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.uploadTestFiles(
                        questionFile,
                        rawQuestionText,
                        combinedAudioFile,
                        audioUrl,
                        partAudioFiles,
                        partAudioIndices,
                        partAudioUrls,
                        title,
                        audioMode,
                        audioDurationSeconds,
                        rawTranscript,
                        rawAnswerKey,
                        autoTranscribe,
                        user))
                .build());
    }

    @PostMapping("/upload-text")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> uploadText(
            @Valid @RequestBody ListeningPasteUploadRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.uploadPastedText(request, user))
                .build());
    }

    @PostMapping("/tests/{testId}/transcribe")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> triggerTranscription(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.triggerTranscription(testId, user))
                .build());
    }

    @PostMapping(value = "/tests/{testId}/upload-diagram", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ListeningDiagramAssetDto>> uploadDiagram(
            @PathVariable UUID testId,
            @RequestParam(defaultValue = "1") int partNumber,
            @RequestParam(required = false) String caption,
            @RequestParam MultipartFile file,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningDiagramAssetDto>builder()
                .result(listeningService.uploadDiagramImage(testId, partNumber, caption, file, user))
                .build());
    }

    @GetMapping("/tests/{testId}/verification")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> getVerificationSummary(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.getVerificationSummary(testId, user))
                .build());
    }

    @GetMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ListeningTestDetailDto>> getTestDetail(
            @PathVariable UUID testId,
            @RequestParam(defaultValue = "false") boolean includeAnswers,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningTestDetailDto>builder()
                .result(listeningService.getTestDetail(testId, user, includeAnswers))
                .build());
    }

    @PutMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> updateTest(
            @PathVariable UUID testId,
            @Valid @RequestBody ListeningTestUpdateRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.updateTest(testId, request, user))
                .build());
    }

    @PostMapping("/tests/{testId}/confirm")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> confirmTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.confirmTest(testId, user))
                .build());
    }

    @DeleteMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<Void>> deleteTest(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        listeningService.deleteTest(testId, user);
        return ResponseEntity.ok(ApiResponse.<Void>builder().message("Deleted listening test.").build());
    }

    @PostMapping("/tests/{testId}/parse-answers")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> parseAnswers(
            @PathVariable UUID testId,
            @Valid @RequestBody ListeningParseAnswersRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.parseAndAttachAnswers(testId, request, user))
                .build());
    }

    @PostMapping("/tests/{testId}/generate-answers")
    public ResponseEntity<ApiResponse<ListeningStructureVerificationDto>> generateAnswers(
            @PathVariable UUID testId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningStructureVerificationDto>builder()
                .result(listeningService.generateAnswersWithAi(testId, user))
                .build());
    }

    @PostMapping("/tests/{testId}/explain-question")
    public ResponseEntity<ApiResponse<ListeningAnswerSpecDto>> explainQuestion(
            @PathVariable UUID testId,
            @Valid @RequestBody ListeningExplainQuestionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningAnswerSpecDto>builder()
                .result(listeningService.explainQuestion(testId, request.getQuestionNumber(), user))
                .build());
    }

    @PostMapping("/contextual-lookup")
    public ResponseEntity<ApiResponse<ListeningContextualLookupResponseDto>> contextualLookup(
            @Valid @RequestBody ListeningContextualLookupRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningContextualLookupResponseDto>builder()
                .result(listeningService.contextualLookup(request, user))
                .build());
    }

    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<ListeningSessionResponseDto>> startSession(
            @Valid @RequestBody ListeningStartSessionRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningSessionResponseDto>builder()
                .result(listeningService.startSession(request, user))
                .build());
    }

    @GetMapping("/sessions")
    public ResponseEntity<ApiResponse<PageResponse<ListeningSessionSummaryDto>>> listMySessions(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ListeningSessionSummaryDto>>builder()
                .result(listeningService.listMySessions(user, page, size))
                .build());
    }

    @GetMapping("/sessions/active")
    public ResponseEntity<ApiResponse<List<ListeningSessionSummaryDto>>> listActiveSessions(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<List<ListeningSessionSummaryDto>>builder()
                .result(listeningService.listActiveSessions(user))
                .build());
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ListeningSessionResponseDto>> getSession(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningSessionResponseDto>builder()
                .result(listeningService.getSession(sessionId, user))
                .build());
    }

    @PatchMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<ListeningSessionResponseDto>> saveSessionProgress(
            @PathVariable UUID sessionId,
            @Valid @RequestBody ListeningSessionSaveRequestDto request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningSessionResponseDto>builder()
                .result(listeningService.saveSessionProgress(sessionId, request, user))
                .build());
    }

    @PostMapping("/sessions/{sessionId}/submit")
    public ResponseEntity<ApiResponse<ListeningSessionResponseDto>> submitSession(
            @PathVariable UUID sessionId,
            @RequestBody(required = false) ListeningSessionSaveRequestDto finalState,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.<ListeningSessionResponseDto>builder()
                .result(listeningService.submitSession(sessionId, finalState, user))
                .build());
    }
}
