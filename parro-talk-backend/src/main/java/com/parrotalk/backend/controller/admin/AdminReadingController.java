package com.parrotalk.backend.controller.admin;

import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionResponseDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingPasteUploadRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingSessionDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingStatsDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingStatusUpdateRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestListRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestSummaryDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestUpdateRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingVisibilityUpdateRequestDto;
import com.parrotalk.backend.dto.reading.ReadingStructureVerificationDto;
import com.parrotalk.backend.dto.reading.ReadingTestDetailDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.admin.AdminReadingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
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
 * REST Controller for administrative IELTS Reading test catalog management,
 * quota-exempt uploads, bulk operations, and session moderation.
 *
 * @author MinhTuMTN
 */
@RestController
@Validated
@RequestMapping("/api/admin/reading")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminReadingController {

    /** Administrative reading management service */
    private final AdminReadingService adminReadingService;

    /**
     * Retrieves aggregate reading test and session KPI metrics.
     *
     * @return admin reading KPI stats
     */
    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<AdminReadingStatsDto>> getStats() {
        return ok(adminReadingService.getStats());
    }

    /**
     * Lists paginated reading tests with admin filters, sorting, owner attribution, and session counts.
     *
     * @param request query filter, sorting, and pagination parameters
     * @return paginated list of admin reading test summaries
     */
    @GetMapping("/tests")
    public ResponseEntity<ApiResponse<PageResponse<AdminReadingTestSummaryDto>>> listTests(
            @Valid @ModelAttribute AdminReadingTestListRequestDto request) {
        return ok(adminReadingService.listTests(request));
    }

    /**
     * Lists distinct non-blank categories across all non-deleted reading tests, sorted alphabetically.
     *
     * @return sorted list of category names
     */
    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<String>>> listCategories() {
        return ok(adminReadingService.listCategories());
    }

    /**
     * Uploads a PDF, DOCX, or TXT file as an administrator (bypassing daily user upload quotas).
     *
     * @param file         uploaded reading document
     * @param title        optional custom title
     * @param testType     optional IELTS module type
     * @param category     optional category/collection
     * @param cefrLevel    optional CEFR level
     * @param visibility   optional visibility (defaults to PUBLIC)
     * @param rawAnswerKey optional raw answer key text
     * @param admin        authenticated administrator
     * @return structure verification summary
     */
    @PostMapping(value = "/tests/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadFile(
            @RequestParam MultipartFile file,
            @RequestParam(required = false) @Size(max = 300, message = "Title must not exceed 300 characters.") String title,
            @RequestParam(required = false) ReadingTestType testType,
            @RequestParam(required = false) @Size(max = 120, message = "Category must not exceed 120 characters.") String category,
            @RequestParam(required = false) @Size(max = 16, message = "CEFR level must not exceed 16 characters.") String cefrLevel,
            @RequestParam(required = false) ReadingTestVisibility visibility,
            @RequestParam(required = false) @Size(max = 25000, message = "Answer key text is too large.") String rawAnswerKey,
            @AuthenticationPrincipal User admin) {
        return ok(adminReadingService.uploadFile(
                file, title, testType, category, cefrLevel, visibility, rawAnswerKey, admin));
    }

    /**
     * Parses pasted raw text into a reading test as an administrator (bypassing daily user upload quotas).
     *
     * @param request pasted text upload payload
     * @param admin   authenticated administrator
     * @return structure verification summary
     */
    @PostMapping("/tests/upload-text")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> uploadText(
            @Valid @RequestBody AdminReadingPasteUploadRequestDto request,
            @AuthenticationPrincipal User admin) {
        return ok(adminReadingService.uploadPastedText(request, admin));
    }

    /**
     * Retrieves full reading test details for administrative inspection and editing,
     * always including the answer key.
     *
     * @param testId reading test ID
     * @return detailed reading test DTO
     */
    @GetMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingTestDetailDto>> getTestDetail(@PathVariable UUID testId) {
        return ok(adminReadingService.getTestDetail(testId));
    }

    /**
     * Updates a reading test's metadata, visibility, status, passages, question groups, and answer key.
     *
     * @param testId  reading test ID
     * @param request updated test payload
     * @return updated structure verification summary
     */
    @PutMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<ReadingStructureVerificationDto>> updateTest(
            @PathVariable UUID testId,
            @Valid @RequestBody AdminReadingTestUpdateRequestDto request) {
        return ok(adminReadingService.updateTest(testId, request));
    }

    /**
     * Updates a reading test's visibility scope (PUBLIC or PRIVATE).
     *
     * @param testId  reading test ID
     * @param request visibility update payload
     * @return refreshed admin reading test summary
     */
    @PatchMapping("/tests/{testId}/visibility")
    public ResponseEntity<ApiResponse<AdminReadingTestSummaryDto>> updateVisibility(
            @PathVariable UUID testId,
            @Valid @RequestBody AdminReadingVisibilityUpdateRequestDto request) {
        return ok(adminReadingService.updateVisibility(testId, request.getVisibility()));
    }

    /**
     * Updates a reading test's readiness status (READY or PENDING_REVIEW).
     *
     * @param testId  reading test ID
     * @param request status update payload
     * @return refreshed admin reading test summary
     */
    @PatchMapping("/tests/{testId}/status")
    public ResponseEntity<ApiResponse<AdminReadingTestSummaryDto>> updateStatus(
            @PathVariable UUID testId,
            @Valid @RequestBody AdminReadingStatusUpdateRequestDto request) {
        return ok(adminReadingService.updateStatus(testId, request.getStatus()));
    }

    /**
     * Executes a bulk administrative action on multiple reading tests.
     *
     * @param request bulk action payload
     * @return affected row count response
     */
    @PostMapping("/tests/bulk-action")
    public ResponseEntity<ApiResponse<AdminReadingBulkActionResponseDto>> bulkAction(
            @Valid @RequestBody AdminReadingBulkActionRequestDto request) {
        return ok(adminReadingService.bulkAction(request));
    }

    /**
     * Soft-deletes a reading test and its associated sessions.
     *
     * @param testId reading test ID
     * @return empty success response
     */
    @DeleteMapping("/tests/{testId}")
    public ResponseEntity<ApiResponse<Void>> deleteTest(@PathVariable UUID testId) {
        adminReadingService.deleteTest(testId);
        return ResponseEntity.ok(ApiResponse.<Void>builder().message("Deleted reading test.").build());
    }

    /**
     * Lists paginated non-deleted sessions associated with a reading test.
     *
     * @param testId reading test ID
     * @param status optional session status filter
     * @param page   zero-based page index
     * @param size   page size
     * @return paginated list of admin reading session DTOs
     */
    @GetMapping("/tests/{testId}/sessions")
    public ResponseEntity<ApiResponse<PageResponse<AdminReadingSessionDto>>> listTestSessions(
            @PathVariable UUID testId,
            @RequestParam(required = false) ReadingSessionStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "15") @Min(1) @Max(100) int size) {
        return ok(adminReadingService.listTestSessions(testId, status, page, size));
    }

    /**
     * Permanently deletes a reading session by ID.
     *
     * @param sessionId reading session ID
     * @return empty success response
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResponse<Void>> deleteSession(@PathVariable UUID sessionId) {
        adminReadingService.deleteSession(sessionId);
        return ResponseEntity.ok(ApiResponse.<Void>builder().message("Deleted reading session.").build());
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T result) {
        return ResponseEntity.ok(ApiResponse.<T>builder().result(result).build());
    }
}
