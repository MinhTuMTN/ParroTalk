package com.parrotalk.backend.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.parrotalk.backend.dto.FeaturedLessonDTO;
import com.parrotalk.backend.dto.LessonResponse;
import com.parrotalk.backend.dto.LessonSearchRequest;
import com.parrotalk.backend.dto.LessonWithProgressDTO;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesResponse;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.LessonService;
import com.parrotalk.backend.service.LessonStudyNotesService;
import com.parrotalk.backend.service.SseService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Lesson Controller.
 * 
 * @author MinhTuMTN
 */
@RestController
@RequestMapping("/api/lessons")
@RequiredArgsConstructor
@Slf4j
public class LessonController {

    /** Lesson Service */
    private final LessonService lessonService;

    /** SSE Service */
    private final SseService sseService;

    /** Study notes service */
    private final LessonStudyNotesService lessonStudyNotesService;

    /** Temporary fixed limit for featured lessons */
    private static final int FEATURED_LESSONS_LIMIT = 2;

    /**
     * Get featured lessons for public landing page.
     * 
     * @return List of featured lessons
     */
    @GetMapping("/featured")
    public ResponseEntity<List<FeaturedLessonDTO>> getFeaturedLessons() {
        return ResponseEntity.ok(lessonService.getFeaturedLessons(FEATURED_LESSONS_LIMIT));
    }

    /**
     * Get list own lessons.
     * 
     * @param request Lesson search request
     * @param user    User
     * @return Page of lessons
     */
    @GetMapping("/mine")
    public ResponseEntity<PageResponse<LessonWithProgressDTO>> listMyLessons(
            @ModelAttribute LessonSearchRequest request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(lessonService.searchMyLessons(request, user));
    }

    /**
     * Get lesson detail.
     * 
     * @param lessonId Lesson ID
     * @return Lesson
     */
    @GetMapping("/{lessonId}")
    public ResponseEntity<LessonResponse> getLessonDetail(
            @PathVariable UUID lessonId,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(lessonService.getAccessibleLessonDetail(lessonId, user));
    }

    /**
     * Get AI study notes (overview, vocabulary &amp; sentence structures) for an accessible lesson.
     * Triggers on-demand async generation on first access when missing or failed.
     */
    @GetMapping("/{lessonId}/study-notes")
    public ResponseEntity<LessonStudyNotesResponse> getLessonStudyNotes(
            @PathVariable UUID lessonId,
            @RequestParam(defaultValue = "vi") String lang,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(lessonStudyNotesService.getStudyNotesForUser(lessonId, user, lang));
    }

    /**
     * Retry failed/missing study notes generation for an accessible lesson.
     */
    @PostMapping("/{lessonId}/study-notes/retry")
    public ResponseEntity<LessonStudyNotesResponse> retryLessonStudyNotes(
            @PathVariable UUID lessonId,
            @RequestParam(defaultValue = "vi") String lang,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.accepted().body(lessonStudyNotesService.retryFailedForUser(lessonId, user, lang));
    }

    /**
     * API to stream lesson status.
     * 
     * @param lessonId Lesson ID
     * @return SSE Emitter
     */
    @GetMapping(path = "/sse/{lessonId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamLessonStatus(@PathVariable UUID lessonId) {
        SseEmitter emitter = sseService.connect(lessonId);

        // Send initial state immediately
        try {
            LessonResponse lesson = lessonService.getLessonStatus(lessonId);
            sseService.sendEvent(lessonId, Map.of(
                    "status", lesson.getStatus(),
                    "progress", lesson.getProgress(),
                    "step", "Connected"));

        } catch (Exception e) {
            log.error("Failed to send initial SSE event for lesson: {}", lessonId, e);
        }

        return emitter;
    }
}
