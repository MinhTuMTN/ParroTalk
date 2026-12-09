package com.parrotalk.backend.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.Hibernate;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.parrotalk.backend.config.AppSetting;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.constant.LessonStatus;
import com.parrotalk.backend.constant.LessonVisibilityStatus;
import com.parrotalk.backend.constant.MediaType;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.SourceType;
import com.parrotalk.backend.constant.TranslationLanguage;
import com.parrotalk.backend.constant.TranslationStatus;
import com.parrotalk.backend.dto.UpdateLessonInfoRequest;
import com.parrotalk.backend.dto.CategoryResponse;
import com.parrotalk.backend.dto.FeaturedLessonDTO;
import com.parrotalk.backend.dto.LessonResponse;
import com.parrotalk.backend.dto.LessonSearchRequest;
import com.parrotalk.backend.dto.LessonWithProgressDTO;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.SegmentBuildResult;
import com.parrotalk.backend.dto.TranscriptionResponse;
import com.parrotalk.backend.dto.SegmentTranslationResponse;
import com.parrotalk.backend.dto.TranslationSummaryResponse;
import com.parrotalk.backend.dto.UpsertSegmentRequest;
import com.parrotalk.backend.dto.dictation.BlankSlotDto;
import com.parrotalk.backend.dto.dictation.SegmentBlanksPayload;
import com.parrotalk.backend.entity.Category;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.mapper.CategoryMapper;
import com.parrotalk.backend.mapper.LessonMapper;
import com.parrotalk.backend.repository.CategoryRepository;
import com.parrotalk.backend.repository.LessonRepository;
import com.parrotalk.backend.repository.LessonStudyNoteRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;
import com.parrotalk.backend.repository.SegmentTranslationRepository;
import com.parrotalk.backend.service.dictation.DictationBlankGenerator;
import com.parrotalk.backend.util.SegmentBlanksCodec;
import com.parrotalk.backend.util.SentenceUtil;
import com.parrotalk.backend.util.YoutubeUtil;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Lesson Service.
 * 
 * @author MinhTuMTN
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LessonService {

    /** Lesson repository */
    private final LessonRepository lessonRepository;

    /** SSE service */
    private final SseService sseService;

    private final LessonMapper lessonMapper;
    private final CategoryMapper categoryMapper;
    private final TranscriptionSegmentRepository transcriptionSegmentRepository;
    private final SegmentTranslationRepository segmentTranslationRepository;
    private final CategoryRepository categoryRepository;
    private final TranslationService translationService;
    private final DictationBlankGenerator blankGenerator;
    private final SegmentBlanksCodec segmentBlanksCodec;
    private final AppSetting appSetting;
    private final LessonStudyNoteRepository lessonStudyNoteRepository;

    /**
     * Create a new lesson
     * 
     * @param fileUrl  Audio file url
     * @param fileHash Audio file hash
     * @param owner    Owner of the lesson
     * @param title    Lesson title
     * @return Lesson
     */
    @Transactional
    public Lesson createLesson(String fileUrl, String fileHash, User owner, String title) {
        boolean isYoutubeUrl = YoutubeUtil.isYoutubeUrl(fileUrl);
        String thumbnailUrl = isYoutubeUrl
                ? YoutubeUtil.getThumbnailUrl(fileUrl)
                : appSetting.getDefaultAudioThumbnail();
        UUID ownerId = owner.getRole() == Role.ADMIN ? null : owner.getId();

        Lesson lesson = Lesson.builder()
                .fileUrl(fileUrl)
                .fileHash(fileHash)
                .ownerId(ownerId)
                .duration(0)
                .title(title)
                .mediaType(isYoutubeUrl ? MediaType.VIDEO : MediaType.AUDIO)
                .sourceType(isYoutubeUrl ? SourceType.YOUTUBE : SourceType.CLOUDINARY)
                .thumbnailUrl(thumbnailUrl)
                .build();
        return lessonRepository.save(lesson);
    }

    /**
     * Find lesson by file hash.
     * 
     * @param fileHash File hash
     * @return Lesson
     */
    public Optional<Lesson> findReusableLesson(String fileHash, User owner) {
        if (owner.getRole() == Role.ADMIN) {
            return lessonRepository.findByFileHashAndOwnerIdIsNull(fileHash);
        }
        return lessonRepository.findByFileHashAndOwnerId(fileHash, owner.getId());
    }

    @Transactional(readOnly = true)
    public LessonResponse getLessonStatus(UUID lessonId) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new RuntimeException("Lesson not found"));

        return lessonMapper.toLessonResponse(lesson);
    }

    /**
     * Get the lesson response.
     * Used by user get lesson status after upload.
     * 
     * @param lessonId Lesson id
     * @return Lesson response
     */
    /**
     * Get lesson detail by ID, caching only completed public lessons.
     *
     * @param lessonId Lesson ID
     * @return Lesson detail response
     */
    @Cacheable(
            value = CacheNames.LESSON_DETAIL_CACHE,
            key = "#lessonId",
            unless = "#result == null || #result.visibilityStatus != T(com.parrotalk.backend.constant.LessonVisibilityStatus).PUBLISHED || #result.status != T(com.parrotalk.backend.constant.LessonStatus).DONE")
    @Transactional
    public LessonResponse getLessonDetail(UUID lessonId) {
        Lesson lesson = lessonRepository.findWithSegmentsById(lessonId)
                .orElseThrow(() -> new RuntimeException("Lesson not found"));

        List<TranscriptionSegment> lessonSegments = lesson.getSegments() != null
                ? lesson.getSegments()
                : List.of();
        SegmentBuildResult segmentResult = buildSegmentResponsesInternal(lessonSegments, true);

        LessonResponse lessonResponse = lessonMapper.toLessonResponse(lesson);
        lessonResponse.setSegments(segmentResult.segments());
        lessonResponse.setTranslationSummary(
                buildTranslationSummaryFromCount(segmentResult.translatedCount(), lessonSegments.size()));

        return lessonResponse;
    }

    @Transactional(readOnly = true)
    public List<LessonResponse> getAllLessons(User user) {
        List<Lesson> lessons;
        if (user.getRole() == Role.ADMIN) {
            lessons = lessonRepository.findAll();
        } else {
            // Logic for regular users: see their own lessons
            lessons = lessonRepository.findAllByOwnerId(user.getId());
        }

        return lessons.stream()
                .map(lessonMapper::toLessonResponse)
                .sorted((j1, j2) -> j2.getCreatedAt().compareTo(j1.getCreatedAt()))
                .collect(Collectors.toList());
    }

    /**
     * Get featured published lessons for public landing page.
     *
     * @param limit Number of lessons to retrieve
     * @return List of featured lessons
     */
    @Cacheable(value = CacheNames.FEATURED_LESSONS_CACHE, key = "#limit")
    @Transactional(readOnly = true)
    public List<FeaturedLessonDTO> getFeaturedLessons(int limit) {
        int pageLimit = Math.min(Math.max(limit, 1), 10);
        List<Lesson> publishedLessons = lessonRepository.findByVisibilityStatusOrderByCreatedAtDesc(
                LessonVisibilityStatus.PUBLISHED,
                Limit.of(pageLimit));
        return publishedLessons.stream()
                .map(lessonMapper::toFeaturedLessonDTO)
                .toList();
    }

    /**
     * Search own lessons.
     * 
     * @param request Lesson search request
     * @param user    User
     * @return Page of lessons
     */
    public PageResponse<LessonWithProgressDTO> searchMyLessons(LessonSearchRequest request, User user) {
        Pageable pageable = PageRequest.of(
                request.getPage(),
                request.getSize(),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<LessonWithProgressDTO> lessonPage = lessonRepository.searchOwnedHiddenLessonsWithProgress(
                request.getQuery(),
                user.getId(),
                pageable);

        return PageResponse.<LessonWithProgressDTO>builder()
                .content(lessonPage.getContent())
                .page(lessonPage.getNumber())
                .size(lessonPage.getSize())
                .totalElements(lessonPage.getTotalElements())
                .totalPages(lessonPage.getTotalPages())
                .build();
    }

    /**
     * Update lesson progress when received from RabbitMQ.
     * 
     * @param lessonId      Lesson ID
     * @param progress      Progress percentage
     * @param step          Current step
     * @param status        Lesson status
     * @param totalSegments Total segments
     */
    @Transactional
    @CacheEvict(value = CacheNames.LESSON_DETAIL_CACHE, key = "#lesson.id")
    public void updateProgress(Lesson lesson, int progress, String step, LessonStatus status, int totalSegments) {
        lesson.setStatus(status);
        if (LessonStatus.DONE.equals(status) && lesson.getOwnerId() == null) {
            lesson.setVisibilityStatus(LessonVisibilityStatus.PUBLISHED);
        }
        lesson.setProgress(progress);
        lesson.setCurrentStep(step);
        lesson.setTotalSegments(totalSegments);

        lessonRepository.save(lesson);

        sseService.sendUpdatedLessonSSE(lesson);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.FEATURED_LESSONS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LESSON_DETAIL_CACHE, key = "#lessonId")
    })
    public void deleteLesson(UUID lessonId) {
        Lesson lesson = lessonRepository.findById(lessonId).orElseThrow(() -> new RuntimeException("Lesson not found"));
        segmentTranslationRepository.deleteBySegmentLessonId(lessonId);
        transcriptionSegmentRepository.deleteByLessonId(lessonId);
        lessonRepository.delete(lesson);
    }

    /**
     * Get list lessons for Admin.
     * 
     * @param query  Search query
     * @param status Lesson status
     * @param page   Page number
     * @param size   Page size
     * @return Page of lessons
     */
    @Transactional(readOnly = true)
    public PageResponse<LessonResponse> searchAdminLessons(
            String query,
            LessonVisibilityStatus status,
            int page,
            int size) {
        return searchAdminLessons(query, status, null, page, size);
    }

    /**
     * Get list lessons for Admin with optional category filter.
     *
     * @param query      Search query
     * @param status     Lesson visibility status
     * @param categoryId Optional category filter
     * @param page       Page number
     * @param size       Page size
     * @return Page of lessons
     */
    @Transactional(readOnly = true)
    public PageResponse<LessonResponse> searchAdminLessons(
            String query,
            LessonVisibilityStatus status,
            UUID categoryId,
            int page,
            int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<Lesson> specification = Specification.where((root, q, cb) -> cb.conjunction());
        if (status != null) {
            specification = specification.and((root, q, cb) -> cb.equal(root.get("visibilityStatus"), status));
        }
        if (StringUtils.isNotBlank(query)) {
            String normalizedQuery = "%" + query.trim().toLowerCase() + "%";
            specification = specification
                    .and((root, q, cb) -> cb.like(cb.lower(root.get("title")), normalizedQuery));
        }
        if (categoryId != null) {
            specification = specification.and((root, q, cb) -> {
                if (q != null) {
                    q.distinct(true);
                }
                return cb.equal(root.join("categories").get("id"), categoryId);
            });
        }
        Page<Lesson> lessonPage = lessonRepository.findAll(specification, pageable);

        List<LessonResponse> content = lessonPage.getContent().stream()
                .map(this::toAdminLessonResponse)
                .collect(Collectors.toList());

        return PageResponse.<LessonResponse>builder()
                .content(content)
                .page(lessonPage.getNumber())
                .size(lessonPage.getSize())
                .totalElements(lessonPage.getTotalElements())
                .totalPages(lessonPage.getTotalPages())
                .build();
    }

    /**
     * Update general information of lesson.
     * 
     * @param lessonId Lesson id
     * @param request  Update lesson request
     * @return Updated lesson response
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.FEATURED_LESSONS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LESSON_DETAIL_CACHE, key = "#lessonId")
    })
    public LessonResponse updateGeneralInformation(UUID lessonId, UpdateLessonInfoRequest request) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));

        lesson.setTitle(request.getTitle().trim());
        lesson.setFileUrl(request.getSource().trim());
        if (request.getStatus() != null) {
            lesson.setVisibilityStatus(request.getStatus());
        }

        if (request.getCategoryIds() != null) {
            Set<Category> categories = request.getCategoryIds().stream()
                    .filter(Objects::nonNull)
                    .map(id -> categoryRepository.findById(UUID.fromString(id))
                            .orElseThrow(() -> new ParroTalkException("Category not found",
                                    HttpStatusCode.valueOf(404))))
                    .collect(Collectors.toCollection(HashSet::new));
            lesson.setCategories(categories);
        }
        lesson = lessonRepository.save(lesson);

        return toAdminLessonResponse(lesson);
    }

    @Transactional
    public LessonResponse getAdminLessonDetail(UUID lessonId) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));

        List<TranscriptionSegment> lessonSegments = transcriptionSegmentRepository
                .findByLessonIdOrderByDisplayOrderAsc(lessonId);
        SegmentBuildResult segmentResult = buildSegmentResponsesInternal(lessonSegments, true);

        LessonResponse response = toAdminLessonResponse(lesson);
        response.setSegments(segmentResult.segments());
        response.setTranslationSummary(
                buildTranslationSummaryFromCount(segmentResult.translatedCount(), lessonSegments.size()));
        return response;
    }

    /**
     * Update lesson visibility.
     * 
     * @param lessonId Lesson ID.
     * @param status   Lesson visibility status.
     * @return Lesson response.
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.FEATURED_LESSONS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LESSON_DETAIL_CACHE, key = "#lessonId")
    })
    public LessonResponse updateLessonVisibility(UUID lessonId, LessonVisibilityStatus status) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
        lesson.setVisibilityStatus(status);
        return toAdminLessonResponse(lessonRepository.save(lesson));
    }

    private LessonResponse toAdminLessonResponse(Lesson lesson) {
        Set<Category> lessonCategories = lesson.getCategories();
        if (lessonCategories != null) {
            Hibernate.initialize(lessonCategories);
        }
        LessonResponse response = lessonMapper.toLessonResponse(lesson);
        Set<CategoryResponse> mappedCategories = lessonCategories == null
                ? Set.of()
                : lessonCategories.stream()
                        .filter(Objects::nonNull)
                        .map(categoryMapper::toCategoryResponse)
                        .collect(Collectors.toSet());
        response.setCategories(mappedCategories);
        return response;
    }

    /**
     * Update lesson segments.
     * 
     * @param lessonId          Lesson id.
     * @param requests          List of upsert segment requests.
     * @param deletedSegmentIds List of deleted segment ids.
     * @return Lesson response.
     */
    @Transactional
    @CacheEvict(value = CacheNames.LESSON_DETAIL_CACHE, key = "#lessonId")
    public LessonResponse updateLessonSegments(
            UUID lessonId,
            List<UpsertSegmentRequest> requests,
            List<UUID> deletedSegmentIds) {

        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));

        validateSegments(requests);

        List<TranscriptionSegment> existingSegments = transcriptionSegmentRepository.findByLessonId(lessonId);
        Map<UUID, TranscriptionSegment> existingById = existingSegments.stream()
                .collect(Collectors.toMap(TranscriptionSegment::getId, s -> s));

        boolean hadDeletedSegments = false;
        if (deletedSegmentIds != null && !deletedSegmentIds.isEmpty()) {
            List<TranscriptionSegment> toDelete = existingSegments.stream()
                    .filter(segment -> deletedSegmentIds.contains(segment.getId()))
                    .collect(Collectors.toList());
            if (!toDelete.isEmpty()) {
                hadDeletedSegments = true;
                segmentTranslationRepository.deleteBySegmentIdInAndTargetLanguage(
                        toDelete.stream().map(TranscriptionSegment::getId).toList(),
                        TranslationLanguage.VIETNAMESE.getCode());
                transcriptionSegmentRepository.deleteAll(toDelete);
            }
        }

        Set<UUID> changedTextSegmentIds = new HashSet<>();
        AtomicBoolean hasNewSegments = new AtomicBoolean(false);
        List<TranscriptionSegment> segmentsNeedingBlanks = new ArrayList<>();
        List<TranscriptionSegment> upserts = requests.stream().map(request -> {
            TranscriptionSegment segment;
            boolean textChangedOrNew = false;
            String trimmedText = request.getText().trim();
            if (request.getId() != null) {
                segment = existingById.get(request.getId());
                if (segment == null) {
                    throw new ParroTalkException("Segment does not belong to lesson", HttpStatusCode.valueOf(400));
                }
                if (!Objects.equals(segment.getText(), trimmedText)) {
                    changedTextSegmentIds.add(segment.getId());
                    textChangedOrNew = true;
                }
            } else {
                segment = new TranscriptionSegment();
                segment.setLesson(lesson);
                hasNewSegments.set(true);
                textChangedOrNew = true;
            }

            segment.setText(trimmedText);
            segment.setStartTime(request.getStartTime());
            segment.setEndTime(request.getEndTime());
            segment.setDisplayOrder(request.getOrder());
            if (textChangedOrNew || segment.getBlanksJson() == null) {
                segment.setDifficulty(SentenceUtil.getSentenceDifficulty(trimmedText));
                segmentsNeedingBlanks.add(segment);
            }
            return segment;
        }).collect(Collectors.toList());

        if (!segmentsNeedingBlanks.isEmpty()) {
            List<String> texts = segmentsNeedingBlanks.stream()
                    .map(TranscriptionSegment::getText)
                    .toList();
            List<SegmentBlanksPayload> payloads = blankGenerator.generateForSegments(texts);
            for (int i = 0; i < segmentsNeedingBlanks.size(); i++) {
                segmentsNeedingBlanks.get(i).setBlanksJson(segmentBlanksCodec.serialize(payloads.get(i)));
            }
        }

        transcriptionSegmentRepository.saveAll(upserts);
        lesson.setTotalSegments(upserts.size());
        lessonRepository.save(lesson);
        if (!changedTextSegmentIds.isEmpty()) {
            segmentTranslationRepository.deleteBySegmentIdInAndTargetLanguage(
                    changedTextSegmentIds,
                    TranslationLanguage.VIETNAMESE.getCode());
        }
        if (hadDeletedSegments || hasNewSegments.get() || !changedTextSegmentIds.isEmpty()) {
            lessonStudyNoteRepository.markReadyNotesStaleByLessonId(lessonId);
        }
        if (hasNewSegments.get() || !changedTextSegmentIds.isEmpty()) {
            scheduleTranslationAfterCommit(lessonId);
        }

        return getAdminLessonDetail(lessonId);
    }

    /**
     * Get accessible lesson detail, caching only completed public lessons.
     *
     * @param lessonId Lesson ID
     * @param user     Authenticated user, or null for guests
     * @return Accessible lesson detail response
     */
    @Cacheable(
            value = CacheNames.LESSON_DETAIL_CACHE,
            key = "#lessonId",
            unless = "#result == null || #result.visibilityStatus != T(com.parrotalk.backend.constant.LessonVisibilityStatus).PUBLISHED || #result.status != T(com.parrotalk.backend.constant.LessonStatus).DONE")
    public LessonResponse getAccessibleLessonDetail(UUID lessonId, User user) {
        Lesson lesson = findAccessibleLesson(lessonId, user);
        List<TranscriptionSegment> lessonSegments = lesson.getSegments() != null
                ? lesson.getSegments()
                : List.of();
        SegmentBuildResult segmentResult = buildSegmentResponsesInternal(lessonSegments, true);

        LessonResponse response = lessonMapper.toLessonResponse(lesson);
        response.setSegments(segmentResult.segments());
        response.setTranslationSummary(
                buildTranslationSummaryFromCount(segmentResult.translatedCount(), lessonSegments.size()));
        return response;
    }

    /**
     * Trigger background generation for translations missing from an admin-managed
     * lesson.
     *
     * @param lessonId Lesson ID
     * @return Current translation summary
     */
    public TranslationSummaryResponse requestAdminTranslationGeneration(UUID lessonId) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
        return requestTranslationGeneration(lesson);
    }

    /**
     * Generate or regenerate one segment translation for an admin-managed lesson.
     *
     * @param lessonId  Lesson ID
     * @param segmentId Segment ID
     * @return Generated translation
     */
    public SegmentTranslationResponse requestAdminSegmentTranslationGeneration(UUID lessonId, UUID segmentId) {
        lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
        TranscriptionSegment segment = transcriptionSegmentRepository.findById(segmentId)
                .orElseThrow(() -> new ParroTalkException("Segment not found", HttpStatusCode.valueOf(404)));
        if (!lessonId.equals(segment.getLesson().getId())) {
            throw new ParroTalkException("Segment does not belong to lesson", HttpStatusCode.valueOf(400));
        }
        return translationService.translateOneSegment(segmentId, TranslationLanguage.VIETNAMESE.getCode());
    }

    /**
     * Validate segments.
     * 
     * @param segments List of segments.
     * @throws ParroTalkException if segments are invalid.
     */
    private void validateSegments(List<UpsertSegmentRequest> segments) {

        // Sort segments by start time
        List<UpsertSegmentRequest> sortedByStart = segments.stream()
                .sorted(Comparator.comparing(UpsertSegmentRequest::getStartTime))
                .collect(Collectors.toList());

        // Validate each segment to ensure startTime is less than endTime
        for (UpsertSegmentRequest segment : segments) {
            if (segment.getStartTime() >= segment.getEndTime()) {
                throw new ParroTalkException("startTime must be less than endTime", HttpStatusCode.valueOf(400));
            }
        }

        // Validate each segment to ensure no overlap
        for (int i = 1; i < sortedByStart.size(); i++) {
            if (sortedByStart.get(i - 1).getEndTime() > sortedByStart.get(i).getStartTime()) {
                throw new ParroTalkException("segments must not overlap", HttpStatusCode.valueOf(400));
            }
        }
    }

    /**
     * Find lesson by id.
     * 
     * @param lessonId Lesson id
     * @return Lesson
     */
    public Optional<Lesson> findById(UUID lessonId) {
        return lessonRepository.findById(lessonId);
    }

    /**
     * Check whether a non-deleted lesson exists by id without loading entity associations.
     *
     * @param lessonId Lesson id
     * @return True if the lesson exists, false otherwise
     */
    public boolean existsById(UUID lessonId) {
        return lessonRepository.existsById(lessonId);
    }

    /**
     * Verify that a non-deleted lesson exists by id, throwing 404 if not found.
     *
     * @param lessonId Lesson id
     */
    public void verifyExistsById(UUID lessonId) {
        if (!lessonRepository.existsById(lessonId)) {
            throw new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404));
        }
    }

    /**
     * Save lesson.
     * 
     * @param lesson Lesson
     */
    @Transactional
    public void save(Lesson lesson) {
        lessonRepository.save(lesson);
    }

    /**
     * Find all broken lessons.
     * 
     * @return List of broken lessons
     */
    public List<Lesson> findAllBrokenLessons() {
        // One hour before now
        LocalDateTime tenHourBefore = LocalDateTime.now().minusHours(10);
        // // Pageable with 50 items per page
        // Pageable pageable = PageRequest.of(0, 50);
        // // Find all lessons with status PROCESSING and created at before one hour
        // before
        // // now
        // return
        // lessonRepository.findAllByStatusAndCreatedAtBefore(LessonStatus.PROCESSING,
        // oneHourBefore, pageable)
        // .getContent();
        // return lessonRepository.findAll();
        return lessonRepository.findAllByStatusAndCreatedAtBefore(LessonStatus.DONE, tenHourBefore);
    }

    /**
     * Find lesson by id for update.
     *
     * @param lessonId Lesson id
     * @return Lesson
     * @throws ParroTalkException if lesson not found
     */
    public Lesson findLessonForUpdate(UUID lessonId) {
        return lessonRepository.findByIdForUpdate(lessonId)
                .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatus.NOT_FOUND));
    }

    /**
     * Build transcription segment responses and resolve translation count.
     *
     * @param segments          Ordered transcription segments
     * @param saveMissingInline Whether to persist newly generated blanks inline
     * @return Built segment responses and translation count
     */
    private SegmentBuildResult buildSegmentResponsesInternal(
            List<TranscriptionSegment> segments,
            boolean saveMissingInline) {
        if (segments.isEmpty()) {
            return new SegmentBuildResult(List.of(), List.of(), 0);
        }

        List<TranscriptionSegment> missingSegments = new ArrayList<>();
        List<SegmentBlanksPayload> parsedPayloads = new ArrayList<>(segments.size());
        for (TranscriptionSegment segment : segments) {
            SegmentBlanksPayload payload = segmentBlanksCodec.deserialize(segment.getBlanksJson());
            parsedPayloads.add(payload);
            if (payload == null) {
                missingSegments.add(segment);
            }
        }

        if (!missingSegments.isEmpty()) {
            List<String> texts = missingSegments.stream()
                    .map(TranscriptionSegment::getText)
                    .toList();
            List<SegmentBlanksPayload> generated = blankGenerator.generateForSegments(texts);
            int genIdx = 0;
            for (int i = 0; i < segments.size(); i++) {
                if (parsedPayloads.get(i) == null) {
                    SegmentBlanksPayload payload = generated.get(genIdx++);
                    parsedPayloads.set(i, payload);
                    segments.get(i).setBlanksJson(segmentBlanksCodec.serialize(payload));
                }
            }
            if (saveMissingInline) {
                transcriptionSegmentRepository.saveAll(missingSegments);
            }
        }

        List<UUID> segmentIds = segments.stream()
                .map(TranscriptionSegment::getId)
                .toList();
        Map<UUID, SegmentTranslationResponse> translationsBySegmentId = segmentTranslationRepository
                .findTranslationsBySegmentIdsAndTargetLanguage(segmentIds, TranslationLanguage.VIETNAMESE.getCode())
                .stream()
                .collect(Collectors.toMap(
                        SegmentTranslationRepository.SegmentTranslationProjection::getSegmentId,
                        translation -> new SegmentTranslationResponse(
                                translation.getTargetLanguage(),
                                translation.getTranslatedText())));

        List<TranscriptionResponse> responses = new ArrayList<>(segments.size());
        for (int i = 0; i < segments.size(); i++) {
            TranscriptionSegment segment = segments.get(i);
            SegmentBlanksPayload payload = parsedPayloads.get(i);
            Map<DictationMode, List<BlankSlotDto>> blanksMap = payload != null && payload.getLevels() != null
                    ? payload.getLevels()
                    : Map.of();

            responses.add(TranscriptionResponse.builder()
                    .id(segment.getId())
                    .text(segment.getText())
                    .start(segment.getStartTime())
                    .end(segment.getEndTime())
                    .order(segment.getDisplayOrder())
                    .difficulty(segment.getDifficulty())
                    .translation(translationsBySegmentId.get(segment.getId()))
                    .wordCount(payload != null ? payload.getWordCount() : null)
                    .suitableForBlanks(payload != null ? payload.isSuitable() : null)
                    .blanks(blanksMap)
                    .build());
        }
        return new SegmentBuildResult(responses, missingSegments, translationsBySegmentId.size());
    }

    /**
     * Build translation summary from an already known translated segment count.
     *
     * @param translatedCount Number of translated segments
     * @param totalSegments   Total number of segments
     * @return Translation summary response
     */
    private TranslationSummaryResponse buildTranslationSummaryFromCount(long translatedCount, int totalSegments) {
        TranslationStatus status = resolveTranslationStatus(translatedCount, totalSegments);
        return new TranslationSummaryResponse(
                TranslationLanguage.VIETNAMESE.getCode(),
                status,
                translatedCount,
                totalSegments);
    }

    /**
     * Build translation summary by counting translated segments in the database.
     *
     * @param lessonId      Lesson ID
     * @param totalSegments Total number of segments
     * @return Translation summary response
     */
    private TranslationSummaryResponse buildTranslationSummary(UUID lessonId, int totalSegments) {
        long translatedCount = segmentTranslationRepository.countBySegmentLessonIdAndTargetLanguage(
                lessonId,
                TranslationLanguage.VIETNAMESE.getCode());
        return buildTranslationSummaryFromCount(translatedCount, totalSegments);
    }

    TranslationStatus resolveTranslationStatus(long translatedCount, int totalSegments) {
        return translatedCount == 0
                ? TranslationStatus.NOT_STARTED
                : translatedCount >= totalSegments
                        ? TranslationStatus.COMPLETED
                        : TranslationStatus.PARTIAL;
    }

    private void scheduleTranslationAfterCommit(UUID lessonId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                translationService.translateMissingSegments(
                        lessonId,
                        TranslationLanguage.VIETNAMESE.getCode());
            }
        });
    }

    /**
     * Find an accessible lesson for the given user or guest.
     *
     * @param lessonId Lesson ID
     * @param user     Authenticated user, or null for guests
     * @return Accessible lesson entity
     */
    private Lesson findAccessibleLesson(UUID lessonId, User user) {
        Optional<Lesson> lesson = user != null
                ? lessonRepository.findAccessibleByIdAndOwnerId(lessonId, user.getId())
                : lessonRepository.findByIdAndVisibilityStatus(lessonId, LessonVisibilityStatus.PUBLISHED);
        return lesson.orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
    }

    private TranslationSummaryResponse requestTranslationGeneration(Lesson lesson) {
        List<TranscriptionSegment> segments = transcriptionSegmentRepository
                .findByLessonIdOrderByDisplayOrderAsc(lesson.getId());
        TranslationSummaryResponse summary = buildTranslationSummary(lesson.getId(), segments.size());
        if (summary.status() != TranslationStatus.COMPLETED && !segments.isEmpty()) {
            translationService.translateMissingSegments(
                    lesson.getId(),
                    TranslationLanguage.VIETNAMESE.getCode());
        }
        return summary;
    }
}
