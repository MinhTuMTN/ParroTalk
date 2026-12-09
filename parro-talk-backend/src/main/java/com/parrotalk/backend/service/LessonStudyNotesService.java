package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.LessonStatus;
import com.parrotalk.backend.constant.LessonStudyNoteStatus;
import com.parrotalk.backend.constant.LessonVisibilityStatus;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.TranslationLanguage;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesContentDto;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesResponse;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.LessonStudyNote;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.LessonRepository;
import com.parrotalk.backend.repository.LessonStudyNoteRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orchestrates lifecycle, checksum staleness detection, single-flight async generation,
 * and retrieval of AI-generated study notes for dictation lessons.
 */
@Service
@Slf4j
public class LessonStudyNotesService {

    private static final Duration GENERATING_STALE_TIMEOUT = Duration.ofMinutes(3);
    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;

    private final LessonStudyNoteRepository studyNoteRepository;
    private final LessonRepository lessonRepository;
    private final TranscriptionSegmentRepository segmentRepository;
    private final LessonStudyNotesAiService aiService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final Executor taskExecutor;

    private final ConcurrentHashMap<String, Boolean> inFlightKeys = new ConcurrentHashMap<>();

    public LessonStudyNotesService(
            LessonStudyNoteRepository studyNoteRepository,
            LessonRepository lessonRepository,
            TranscriptionSegmentRepository segmentRepository,
            LessonStudyNotesAiService aiService,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            @Qualifier("applicationTaskExecutor") Executor taskExecutor) {
        this.studyNoteRepository = studyNoteRepository;
        this.lessonRepository = lessonRepository;
        this.segmentRepository = segmentRepository;
        this.aiService = aiService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.taskExecutor = taskExecutor;
    }

    /**
     * Retrieves study notes for a learner/viewer, triggering background generation on demand
     * when missing, failed, or stuck in a timed-out generating state.
     */
    public LessonStudyNotesResponse getStudyNotesForUser(UUID lessonId, User user, String targetLanguage) {
        String lang = normalizeLanguage(targetLanguage);
        Lesson lesson = findAccessibleLesson(lessonId, user);
        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);

        if (lesson.getStatus() != LessonStatus.DONE || segments.isEmpty()) {
            return buildEmptyResponse(lessonId, lang, LessonStudyNoteStatus.PENDING, false, null);
        }

        String currentChecksum = computeSegmentsChecksum(segments);
        Optional<LessonStudyNote> existingOpt = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang);

        if (existingOpt.isPresent()) {
            LessonStudyNote existing = existingOpt.get();
            LessonStudyNoteStatus status = existing.getStatus();
            if (status == LessonStudyNoteStatus.READY || status == LessonStudyNoteStatus.STALE) {
                return toResponse(existing, lessonId, currentChecksum);
            }
            if (status == LessonStudyNoteStatus.GENERATING && !isGenerationTimedOut(existing, lessonId)) {
                return toResponse(existing, lessonId, currentChecksum);
            }
        }

        UUID triggerUserId = user != null ? user.getId() : null;
        return markGeneratingAndDispatchAsync(lessonId, lang, currentChecksum, triggerUserId);
    }

    /**
     * Retries generation for a learner only when the existing note is missing, pending, failed, or stuck.
     * Never forces regeneration of already READY notes for non-admin callers.
     */
    public LessonStudyNotesResponse retryFailedForUser(UUID lessonId, User user, String targetLanguage) {
        String lang = normalizeLanguage(targetLanguage);
        Lesson lesson = findAccessibleLesson(lessonId, user);
        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);

        if (lesson.getStatus() != LessonStatus.DONE || segments.isEmpty()) {
            return buildEmptyResponse(lessonId, lang, LessonStudyNoteStatus.PENDING, false, null);
        }

        String currentChecksum = computeSegmentsChecksum(segments);
        Optional<LessonStudyNote> existingOpt = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang);
        if (existingOpt.isPresent()) {
            LessonStudyNote existing = existingOpt.get();
            LessonStudyNoteStatus status = existing.getStatus();
            if (status == LessonStudyNoteStatus.READY || status == LessonStudyNoteStatus.STALE) {
                return toResponse(existing, lessonId, currentChecksum);
            }
            if (status == LessonStudyNoteStatus.GENERATING && !isGenerationTimedOut(existing, lessonId)) {
                return toResponse(existing, lessonId, currentChecksum);
            }
        }

        UUID triggerUserId = user != null ? user.getId() : null;
        return markGeneratingAndDispatchAsync(lessonId, lang, currentChecksum, triggerUserId);
    }

    /**
     * Reads current study notes state for Admin preview without auto-triggering AI generation.
     */
    public LessonStudyNotesResponse getStudyNotesForAdmin(UUID lessonId, String targetLanguage) {
        String lang = normalizeLanguage(targetLanguage);
        lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));

        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
        String currentChecksum = segments.isEmpty() ? null : computeSegmentsChecksum(segments);

        Optional<LessonStudyNote> existingOpt = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang);
        if (existingOpt.isEmpty()) {
            return buildEmptyResponse(lessonId, lang, LessonStudyNoteStatus.PENDING, false, null);
        }
        return toResponse(existingOpt.get(), lessonId, currentChecksum);
    }

    /**
     * Forces async regeneration of study notes for Admin management.
     */
    public LessonStudyNotesResponse requestAdminRegeneration(UUID lessonId, String targetLanguage, UUID adminUserId) {
        String lang = normalizeLanguage(targetLanguage);
        lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));

        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
        if (segments.isEmpty()) {
            throw new ParroTalkException("Lesson has no segments to analyze", HttpStatusCode.valueOf(400));
        }

        String currentChecksum = computeSegmentsChecksum(segments);
        return markGeneratingAndDispatchAsync(lessonId, lang, currentChecksum, adminUserId);
    }

    /**
     * Triggers background study notes generation after transcription finishes if none is ready for current segments.
     */
    public void triggerAsyncGenerationIfAbsent(UUID lessonId, String targetLanguage) {
        String lang = normalizeLanguage(targetLanguage);
        Lesson lesson = lessonRepository.findById(lessonId).orElse(null);
        if (lesson == null || lesson.getStatus() != LessonStatus.DONE) {
            return;
        }
        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
        if (segments.isEmpty()) {
            return;
        }

        String currentChecksum = computeSegmentsChecksum(segments);
        Optional<LessonStudyNote> existingOpt = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang);
        if (existingOpt.isPresent()) {
            LessonStudyNote existing = existingOpt.get();
            if (existing.getStatus() == LessonStudyNoteStatus.READY
                    && Objects.equals(currentChecksum, existing.getSegmentsChecksum())) {
                return;
            }
            if (existing.getStatus() == LessonStudyNoteStatus.GENERATING && !isGenerationTimedOut(existing, lessonId)) {
                return;
            }
        }

        markGeneratingAndDispatchAsync(lessonId, lang, currentChecksum, null);
    }

    /**
     * Computes deterministic SHA-256 checksum across ordered lesson segments to detect transcript drift.
     */
    public String computeSegmentsChecksum(List<TranscriptionSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            TranscriptionSegment seg = segments.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(seg.getId() != null ? seg.getId().toString() : "no-id")
                    .append(':')
                    .append(seg.getText() != null ? seg.getText().trim() : "");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private LessonStudyNotesResponse markGeneratingAndDispatchAsync(
            UUID lessonId,
            String lang,
            String currentChecksum,
            UUID triggerUserId) {
        String key = buildFlightKey(lessonId, lang);
        boolean acquired = inFlightKeys.putIfAbsent(key, Boolean.TRUE) == null;

        LessonStudyNote savedNote = transactionTemplate.execute(status -> {
            Lesson lesson = lessonRepository.findById(lessonId)
                    .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
            LessonStudyNote note = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang)
                    .orElseGet(() -> LessonStudyNote.builder()
                            .lesson(lesson)
                            .targetLanguage(lang)
                            .build());
            note.setStatus(LessonStudyNoteStatus.GENERATING);
            note.setErrorMessage(null);
            note.setUpdatedAt(LocalDateTime.now());
            return studyNoteRepository.save(note);
        });

        LessonStudyNotesResponse immediateResponse = savedNote != null
                ? toResponse(savedNote, lessonId, currentChecksum)
                : buildEmptyResponse(lessonId, lang, LessonStudyNoteStatus.GENERATING, false, null);

        if (acquired) {
            try {
                CompletableFuture.runAsync(
                        () -> executeGenerationAsync(lessonId, lang, triggerUserId, key),
                        taskExecutor);
            } catch (RuntimeException ex) {
                inFlightKeys.remove(key);
                persistFailedState(lessonId, lang, ex.getMessage());
                throw ex;
            }
        }

        return immediateResponse;
    }

    void executeGenerationAsync(UUID lessonId, String lang, UUID triggerUserId, String flightKey) {
        try {
            GenerationContext context = transactionTemplate.execute(status -> {
                Lesson lesson = lessonRepository.findById(lessonId).orElse(null);
                if (lesson == null) {
                    return null;
                }
                List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
                if (segments.isEmpty()) {
                    return null;
                }
                // Detach data needed outside transaction
                return new GenerationContext(lesson, segments, computeSegmentsChecksum(segments));
            });

            if (context == null) {
                persistFailedState(lessonId, lang, "Lesson or segments not found");
                return;
            }

            AiCallResult<LessonStudyNotesContentDto> result = aiService.generateAndEnrich(
                    context.lesson(),
                    context.segments(),
                    lang,
                    triggerUserId);

            String serializedContent = objectMapper.writeValueAsString(result.data());
            ProviderModelParts pm = parseProviderModel(result.providerModel());

            transactionTemplate.executeWithoutResult(status -> {
                Lesson lessonRef = lessonRepository.findById(lessonId).orElse(null);
                if (lessonRef == null) {
                    return;
                }
                LessonStudyNote note = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang)
                        .orElseGet(() -> LessonStudyNote.builder()
                                .lesson(lessonRef)
                                .targetLanguage(lang)
                                .build());
                note.setStatus(LessonStudyNoteStatus.READY);
                note.setContentJson(serializedContent);
                note.setSegmentsChecksum(context.checksum());
                note.setProvider(pm.provider());
                note.setModel(pm.model());
                note.setErrorMessage(null);
                note.setGeneratedAt(LocalDateTime.now());
                studyNoteRepository.save(note);
            });
        } catch (Exception ex) {
            log.error("Failed generating study notes for lesson={} lang={}", lessonId, lang, ex);
            persistFailedState(lessonId, lang, ex.getMessage());
        } finally {
            inFlightKeys.remove(flightKey);
        }
    }

    private void persistFailedState(UUID lessonId, String lang, String rawError) {
        String truncated = truncateError(rawError);
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Lesson lesson = lessonRepository.findById(lessonId).orElse(null);
                if (lesson == null) {
                    return;
                }
                LessonStudyNote note = studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, lang)
                        .orElseGet(() -> LessonStudyNote.builder()
                                .lesson(lesson)
                                .targetLanguage(lang)
                                .build());
                note.setStatus(LessonStudyNoteStatus.FAILED);
                note.setErrorMessage(truncated);
                studyNoteRepository.save(note);
            });
        } catch (RuntimeException dbEx) {
            log.error("Failed persisting FAILED study notes state for lesson={}", lessonId, dbEx);
        }
    }

    private LessonStudyNotesResponse toResponse(LessonStudyNote note, UUID lessonId, String currentChecksum) {
        LessonStudyNotesContentDto parsed = deserializeContent(note.getContentJson());
        boolean checksumMismatch = currentChecksum != null
                && note.getSegmentsChecksum() != null
                && !Objects.equals(currentChecksum, note.getSegmentsChecksum());
        boolean stale = note.getStatus() == LessonStudyNoteStatus.STALE
                || (note.getStatus() == LessonStudyNoteStatus.READY && checksumMismatch);

        return LessonStudyNotesResponse.builder()
                .lessonId(lessonId)
                .targetLanguage(note.getTargetLanguage())
                .status(note.getStatus())
                .stale(stale)
                .overview(parsed != null ? parsed.getOverview() : null)
                .vocabularies(parsed != null && parsed.getVocabularies() != null ? parsed.getVocabularies() : List.of())
                .structures(parsed != null && parsed.getStructures() != null ? parsed.getStructures() : List.of())
                .provider(note.getProvider())
                .model(note.getModel())
                .errorMessage(note.getErrorMessage())
                .generatedAt(note.getGeneratedAt())
                .updatedAt(note.getUpdatedAt())
                .build();
    }

    private LessonStudyNotesResponse buildEmptyResponse(
            UUID lessonId,
            String lang,
            LessonStudyNoteStatus status,
            boolean stale,
            String errorMessage) {
        return LessonStudyNotesResponse.builder()
                .lessonId(lessonId)
                .targetLanguage(lang)
                .status(status)
                .stale(stale)
                .vocabularies(List.of())
                .structures(List.of())
                .errorMessage(errorMessage)
                .build();
    }

    private LessonStudyNotesContentDto deserializeContent(String contentJson) {
        if (StringUtils.isBlank(contentJson)) {
            return null;
        }
        try {
            return objectMapper.readValue(contentJson, LessonStudyNotesContentDto.class);
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize study notes content JSON: {}", e.getMessage());
            return null;
        }
    }

    private Lesson findAccessibleLesson(UUID lessonId, User user) {
        Optional<Lesson> lesson;
        if (user == null) {
            lesson = lessonRepository.findByIdAndVisibilityStatus(lessonId, LessonVisibilityStatus.PUBLISHED);
        } else if (user.getRole() == Role.ADMIN) {
            lesson = lessonRepository.findById(lessonId);
        } else {
            lesson = lessonRepository.findAccessibleByIdAndOwnerId(lessonId, user.getId());
        }
        return lesson.orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
    }

    private boolean isGenerationTimedOut(LessonStudyNote note, UUID lessonId) {
        if (inFlightKeys.containsKey(buildFlightKey(lessonId, note.getTargetLanguage()))) {
            return false;
        }
        LocalDateTime reference = note.getUpdatedAt() != null ? note.getUpdatedAt() : note.getCreatedAt();
        if (reference == null) {
            return true;
        }
        return reference.isBefore(LocalDateTime.now().minus(GENERATING_STALE_TIMEOUT));
    }

    private String normalizeLanguage(String targetLanguage) {
        if (StringUtils.isBlank(targetLanguage)) {
            return TranslationLanguage.VIETNAMESE.getCode();
        }
        return targetLanguage.trim().toLowerCase(Locale.ROOT);
    }

    private String buildFlightKey(UUID lessonId, String lang) {
        return lessonId + ":" + lang;
    }

    private ProviderModelParts parseProviderModel(String providerModel) {
        if (StringUtils.isBlank(providerModel)) {
            return new ProviderModelParts(null, null);
        }
        int colonIdx = providerModel.indexOf(':');
        if (colonIdx <= 0 || colonIdx >= providerModel.length() - 1) {
            return new ProviderModelParts(null, providerModel.trim());
        }
        return new ProviderModelParts(
                providerModel.substring(0, colonIdx).trim(),
                providerModel.substring(colonIdx + 1).trim());
    }

    private String truncateError(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "Failed to generate lesson study notes.";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_ERROR_MESSAGE_LENGTH
                ? trimmed.substring(0, MAX_ERROR_MESSAGE_LENGTH)
                : trimmed;
    }

    private record GenerationContext(
            Lesson lesson,
            List<TranscriptionSegment> segments,
            String checksum) {}

    private record ProviderModelParts(String provider, String model) {}
}
