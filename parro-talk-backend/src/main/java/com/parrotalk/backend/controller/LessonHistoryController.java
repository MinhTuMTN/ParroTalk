package com.parrotalk.backend.controller;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.LessonHistoryDetailResponse;
import com.parrotalk.backend.dto.LessonHistorySummaryDto;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.service.LessonHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST controller for viewing and managing dictation learning history.
 */
@RestController
@RequestMapping("/api/lessons/history")
@RequiredArgsConstructor
public class LessonHistoryController {

    private final LessonHistoryService lessonHistoryService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<LessonHistorySummaryDto>>> getGroupedHistory(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(required = false) DictationMode mode,
            @RequestParam(defaultValue = "latest") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @AuthenticationPrincipal User user) {
        UUID userId = requireUserId(user);
        PageResponse<LessonHistorySummaryDto> response = lessonHistoryService.getGroupedHistory(
                userId, query, mode, sort, page, size);
        return ResponseEntity.ok(ApiResponse.<PageResponse<LessonHistorySummaryDto>>builder()
                .result(response)
                .build());
    }

    @GetMapping("/lesson/{lessonId}")
    public ResponseEntity<ApiResponse<LessonHistoryDetailResponse>> getLessonHistoryDetail(
            @PathVariable UUID lessonId,
            @RequestParam(required = false) UUID attemptId,
            @AuthenticationPrincipal User user) {
        UUID userId = requireUserId(user);
        LessonHistoryDetailResponse response = lessonHistoryService.getLessonHistoryDetail(
                userId, lessonId, attemptId);
        return ResponseEntity.ok(ApiResponse.<LessonHistoryDetailResponse>builder()
                .result(response)
                .build());
    }

    @DeleteMapping("/{historyId}")
    public ResponseEntity<ApiResponse<Void>> deleteHistoryAttempt(
            @PathVariable UUID historyId,
            @AuthenticationPrincipal User user) {
        UUID userId = requireUserId(user);
        lessonHistoryService.deleteHistoryAttempt(userId, historyId);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .message("Deleted history attempt successfully")
                .build());
    }

    private UUID requireUserId(User user) {
        if (user == null || user.getId() == null) {
            throw new ParroTalkException("Authentication is required.", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
        return user.getId();
    }
}
