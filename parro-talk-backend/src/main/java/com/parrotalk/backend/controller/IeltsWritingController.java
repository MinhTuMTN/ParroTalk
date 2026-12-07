package com.parrotalk.backend.controller;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ielts.IeltsAnalyticsDto;
import com.parrotalk.backend.dto.ielts.IeltsChartUploadResponseDto;
import com.parrotalk.backend.dto.ielts.IeltsCompleteTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsGradeSubmissionRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptCoachingDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCreateRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsSaveDraftRequest;
import com.parrotalk.backend.dto.ielts.IeltsStartTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionSummaryDto;
import com.parrotalk.backend.dto.ielts.IeltsTestResponseDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.ielts.service.IeltsWritingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/ielts-writing")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class IeltsWritingController {

    private final IeltsWritingService ieltsWritingService;

    @GetMapping("/prompts")
    public ResponseEntity<ApiResponse<PageResponse<IeltsPromptDto>>> listPrompts(
            @RequestParam(required = false) IeltsPromptSource source,
            @RequestParam(required = false) IeltsModule module,
            @RequestParam(required = false) IeltsTaskType taskType,
            @RequestParam(required = false) IeltsQuestionType questionType,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<IeltsPromptDto> result = ieltsWritingService.listPrompts(
                getCurrentUser(), source, module, taskType, questionType, search, page, size);
        return ResponseEntity.ok(ApiResponse.<PageResponse<IeltsPromptDto>>builder()
                .code(1000)
                .result(result)
                .build());
    }

    @GetMapping("/prompts/{promptId}")
    public ResponseEntity<ApiResponse<IeltsPromptDto>> getPrompt(@PathVariable UUID promptId) {
        IeltsPromptDto dto = ieltsWritingService.getPrompt(promptId, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping("/prompts/custom")
    public ResponseEntity<ApiResponse<IeltsPromptDto>> createCustomPrompt(
            @Valid @RequestBody IeltsPromptCreateRequest request) {
        IeltsPromptDto dto = ieltsWritingService.createCustomPrompt(request, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping(value = "/prompts/upload-chart", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<IeltsChartUploadResponseDto>> uploadChart(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "promptText", required = false) String promptText) {
        IeltsChartUploadResponseDto response = ieltsWritingService.uploadAndExtractChart(
                file, promptText, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsChartUploadResponseDto>builder()
                .code(1000)
                .result(response)
                .build());
    }

    @PostMapping("/prompts/{promptId}/coaching")
    public ResponseEntity<ApiResponse<IeltsPromptCoachingDto>> getCoaching(
            @PathVariable UUID promptId,
            @RequestParam(value = "lang", required = false) String lang) {
        IeltsPromptCoachingDto dto = ieltsWritingService.getOrGenerateCoaching(promptId, lang, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsPromptCoachingDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping("/tests")
    public ResponseEntity<ApiResponse<IeltsTestResponseDto>> startTest(
            @Valid @RequestBody IeltsStartTestRequest request) {
        IeltsTestResponseDto dto = ieltsWritingService.startTest(request, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsTestResponseDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @GetMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<IeltsTestResponseDto>> getTest(@PathVariable UUID testId) {
        IeltsTestResponseDto dto = ieltsWritingService.getTest(testId, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsTestResponseDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping("/tests/{testId}/complete")
    public ResponseEntity<ApiResponse<IeltsTestResponseDto>> completeTest(
            @PathVariable UUID testId,
            @Valid @RequestBody IeltsCompleteTestRequest request) {
        IeltsTestResponseDto dto = ieltsWritingService.completeFullTest(testId, request, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsTestResponseDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PutMapping("/submissions/{submissionId}/draft")
    public ResponseEntity<ApiResponse<IeltsSubmissionDetailDto>> saveDraft(
            @PathVariable UUID submissionId,
            @Valid @RequestBody IeltsSaveDraftRequest request) {
        IeltsSubmissionDetailDto dto = ieltsWritingService.saveDraft(submissionId, request, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsSubmissionDetailDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping("/submissions/{submissionId}/grade")
    public ResponseEntity<ApiResponse<IeltsSubmissionDetailDto>> gradeSubmission(
            @PathVariable UUID submissionId,
            @Valid @RequestBody(required = false) IeltsGradeSubmissionRequest request) {
        IeltsSubmissionDetailDto dto = ieltsWritingService.gradeSubmission(submissionId, request, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsSubmissionDetailDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @PostMapping("/submissions/{submissionId}/revise")
    public ResponseEntity<ApiResponse<IeltsSubmissionDetailDto>> reviseSubmission(
            @PathVariable UUID submissionId) {
        IeltsSubmissionDetailDto dto = ieltsWritingService.reviseSubmission(submissionId, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsSubmissionDetailDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @GetMapping("/submissions")
    public ResponseEntity<ApiResponse<PageResponse<IeltsSubmissionSummaryDto>>> listSubmissions(
            @RequestParam(required = false) IeltsModule module,
            @RequestParam(required = false) IeltsTaskType taskType,
            @RequestParam(required = false) IeltsSubmissionStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        PageResponse<IeltsSubmissionSummaryDto> result = ieltsWritingService.listSubmissions(
                getCurrentUser(), module, taskType, status, page, size);
        return ResponseEntity.ok(ApiResponse.<PageResponse<IeltsSubmissionSummaryDto>>builder()
                .code(1000)
                .result(result)
                .build());
    }

    @GetMapping("/submissions/{submissionId}")
    public ResponseEntity<ApiResponse<IeltsSubmissionDetailDto>> getSubmissionDetail(
            @PathVariable UUID submissionId) {
        IeltsSubmissionDetailDto dto = ieltsWritingService.getSubmissionDetail(submissionId, getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsSubmissionDetailDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    @GetMapping("/analytics")
    public ResponseEntity<ApiResponse<IeltsAnalyticsDto>> getAnalytics() {
        IeltsAnalyticsDto dto = ieltsWritingService.getAnalytics(getCurrentUser());
        return ResponseEntity.ok(ApiResponse.<IeltsAnalyticsDto>builder()
                .code(1000)
                .result(dto)
                .build());
    }

    private User getCurrentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User u && u.getId() != null) {
            return u;
        }
        return null;
    }
}
