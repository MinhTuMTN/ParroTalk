package com.parrotalk.backend.service.listening;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningSessionStatus;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTimerMode;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.listening.ListeningAnnotationDto;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningCategoryCountDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupRequestDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupResponseDto;
import com.parrotalk.backend.dto.listening.ListeningDiagramAssetDto;
import com.parrotalk.backend.dto.listening.ListeningFreeNoteDto;
import com.parrotalk.backend.dto.listening.ListeningGradingResultDto;
import com.parrotalk.backend.dto.listening.ListeningParseAnswersRequestDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningPasteUploadRequestDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.dto.listening.ListeningSessionResponseDto;
import com.parrotalk.backend.dto.listening.ListeningSessionSaveRequestDto;
import com.parrotalk.backend.dto.listening.ListeningSessionSummaryDto;
import com.parrotalk.backend.dto.listening.ListeningStartSessionRequestDto;
import com.parrotalk.backend.dto.listening.ListeningStructureVerificationDto;
import com.parrotalk.backend.dto.listening.ListeningTestDetailDto;
import com.parrotalk.backend.dto.listening.ListeningTestListRequestDto;
import com.parrotalk.backend.dto.listening.ListeningTestSummaryDto;
import com.parrotalk.backend.dto.listening.ListeningTestUpdateRequestDto;
import com.parrotalk.backend.dto.listening.ListeningTranscriptSegmentDto;
import com.parrotalk.backend.dto.listening.ListeningUiPreferencesDto;
import com.parrotalk.backend.entity.ListeningSession;
import com.parrotalk.backend.entity.ListeningTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.mapper.ListeningTestMapper;
import com.parrotalk.backend.repository.ListeningSessionRepository;
import com.parrotalk.backend.repository.ListeningTestRepository;
import com.parrotalk.backend.service.AudioTaskProducer;
import com.parrotalk.backend.service.StorageService;
import com.parrotalk.backend.service.UserLearningActivityService;
import com.parrotalk.backend.service.reading.ReadingDocumentExtractor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Core application service for IELTS Listening test management, audio/document upload,
 * async transcription dispatch, AI parsing/solving, and practice/exam session lifecycle.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ListeningService {

    private static final long ONE_DAY_SECONDS = 86_400L;
    private static final long MAX_DIAGRAM_FILE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> SUPPORTED_AUDIO_EXTENSIONS = Set.of(".mp3", ".wav", ".m4a", ".ogg", ".webm");
    private static final Set<String> ALLOWED_DIAGRAM_CONTENT_TYPES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/webp", "image/svg+xml");
    private static final int EXAM_POST_AUDIO_CHECK_SECONDS = 120;

    @Value("${app.listening.upload-limit.standard:2}")
    private int userDailyUploadLimit;

    @Value("${app.listening.upload-limit.pro:30}")
    private int proUserDailyUploadLimit;

    private final ListeningTestRepository listeningTestRepository;
    private final ListeningSessionRepository listeningSessionRepository;
    private final ReadingDocumentExtractor documentExtractor;
    private final ListeningParserAiService parserAiService;
    private final ListeningParsedStructureValidator structureValidator;
    private final ListeningAnswerGrader answerGrader;
    private final StorageService storageService;
    private final AudioTaskProducer audioTaskProducer;
    private final UserLearningActivityService learningActivityService;
    private final ObjectMapper objectMapper;
    private final ListeningTestMapper listeningTestMapper;

    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE,
            key = "(#request.category != null ? #request.category.trim() : null) + ':' + (#request.cefrLevel != null ? #request.cefrLevel.trim().toUpperCase() : null) + ':' + #request.partCount + ':' + #request.questionType + ':' + #request.page + ':' + #request.size",
            condition = "#request.search == null || #request.search.isBlank()")
    public PageResponse<ListeningTestSummaryDto> listPublicTests(ListeningTestListRequestDto request) {
        Pageable pageable = PageRequest.of(request.getPage(), request.getSize());
        Page<ListeningTestSummaryDto> resultPage = listeningTestRepository.findPublicSummaries(request, pageable);
        return PageResponse.<ListeningTestSummaryDto>builder()
                .content(resultPage.getContent())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalElements(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.LISTENING_CATEGORIES_CACHE, key = "'ALL'")
    public List<ListeningCategoryCountDto> listPublicCategories() {
        return listeningTestRepository.findAllPublicCategoryCounts();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.LISTENING_MY_TESTS_CACHE, key = "#user.id + ':' + #page + ':' + #size")
    public PageResponse<ListeningTestSummaryDto> listMyTests(User user, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<ListeningTestSummaryDto> resultPage = listeningTestRepository.findOwnerSummaries(user.getId(), pageable);
        return PageResponse.<ListeningTestSummaryDto>builder()
                .content(resultPage.getContent())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalElements(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .build();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true)
    })
    public ListeningStructureVerificationDto uploadTestFiles(
            MultipartFile questionFile,
            String rawQuestionText,
            MultipartFile combinedAudioFile,
            String audioUrl,
            List<MultipartFile> partAudioFiles,
            List<Integer> partAudioIndices,
            List<String> partAudioUrls,
            String title,
            ListeningAudioMode audioMode,
            Integer audioDurationSeconds,
            String rawTranscript,
            String rawAnswerKey,
            boolean autoTranscribe,
            User user) {

        enforceUploadQuota(user);

        String extractedText = StringUtils.defaultString(rawQuestionText);
        List<ListeningDiagramAssetDto> extractedImages = new ArrayList<>();
        ListeningSourceType sourceType = ListeningSourceType.TEXT_PASTE;
        String sourceFileName = null;

        if (questionFile != null && !questionFile.isEmpty()) {
            ReadingDocumentExtractor.ExtractedDocument doc = documentExtractor.extract(questionFile);
            extractedText = doc.getText();
            sourceFileName = doc.getOriginalFilename();
            sourceType = switch (doc.getSourceType()) {
                case PDF_UPLOAD -> ListeningSourceType.PDF_UPLOAD;
                case DOCX_UPLOAD -> ListeningSourceType.DOCX_UPLOAD;
                case TXT_UPLOAD -> ListeningSourceType.TXT_UPLOAD;
                default -> ListeningSourceType.AUDIO_UPLOAD;
            };
            if (doc.getEmbeddedImages() != null) {
                for (var img : doc.getEmbeddedImages()) {
                    extractedImages.add(ListeningDiagramAssetDto.builder()
                            .id(img.getId())
                            .caption(img.getCaption())
                            .imageDataUrl(img.getImageDataUrl())
                            .hotspots(new ArrayList<>())
                            .build());
                }
            }
        } else if ((combinedAudioFile != null && !combinedAudioFile.isEmpty())
                || (partAudioFiles != null && partAudioFiles.stream().anyMatch(f -> f != null && !f.isEmpty()))) {
            sourceType = ListeningSourceType.AUDIO_UPLOAD;
        }

        if (StringUtils.isBlank(extractedText)) {
            throw new ParroTalkException(ErrorCode.LISTENING_EMPTY_CONTENT);
        }

        ListeningAudioMode effectiveMode = audioMode != null
                ? audioMode
                : ((partAudioFiles != null && !partAudioFiles.isEmpty()) || (partAudioUrls != null && !partAudioUrls.isEmpty())
                        ? ListeningAudioMode.PER_PART
                        : ListeningAudioMode.SINGLE_COMBINED);

        String storedGlobalAudioUrl = StringUtils.trimToNull(audioUrl);
        if (combinedAudioFile != null && !combinedAudioFile.isEmpty()) {
            validateAudioFile(combinedAudioFile);
            storedGlobalAudioUrl = storeMediaFile(combinedAudioFile, "listening/audio-" + UUID.randomUUID());
            if (sourceFileName == null) {
                sourceFileName = combinedAudioFile.getOriginalFilename();
            }
        }

        Map<Integer, String> storedPartUrlsByNumber = new LinkedHashMap<>();
        if (partAudioUrls != null) {
            for (int i = 0; i < partAudioUrls.size(); i++) {
                String u = StringUtils.trimToNull(partAudioUrls.get(i));
                if (u != null) {
                    storedPartUrlsByNumber.put(i + 1, u);
                }
            }
        }
        if (partAudioFiles != null && !partAudioFiles.isEmpty()) {
            for (int i = 0; i < partAudioFiles.size(); i++) {
                MultipartFile pf = partAudioFiles.get(i);
                if (pf != null && !pf.isEmpty()) {
                    validateAudioFile(pf);
                    int targetPartNum = (partAudioIndices != null
                            && i < partAudioIndices.size()
                            && partAudioIndices.get(i) != null
                            && partAudioIndices.get(i) >= 1)
                            ? partAudioIndices.get(i)
                            : (i + 1);
                    String url = storeMediaFile(pf, "listening/part-" + targetPartNum + "-" + UUID.randomUUID());
                    storedPartUrlsByNumber.put(targetPartNum, url);
                }
            }
        }

        int safeDuration = audioDurationSeconds != null ? Math.max(0, audioDurationSeconds) : 0;
        ListeningParsedStructureValidator.NormalizedListeningTest normalized =
                parserAiService.parseStructureFromDocument(
                        title,
                        effectiveMode,
                        storedGlobalAudioUrl,
                        safeDuration,
                        extractedText,
                        rawTranscript,
                        rawAnswerKey,
                        extractedImages,
                        user);

        // Attach per-part audio URLs when uploaded in PER_PART mode
        if (effectiveMode == ListeningAudioMode.PER_PART && !storedPartUrlsByNumber.isEmpty()) {
            for (ListeningPartDto part : normalized.getParts()) {
                String url = storedPartUrlsByNumber.get(part.getPartNumber());
                if (StringUtils.isNotBlank(url)) {
                    part.setAudioUrl(url);
                }
            }
        }

        // Attach raw transcript text as initial segment if transcript text was pasted without timestamps
        ListeningTranscriptStatus transcriptStatus = resolveInitialTranscriptStatus(normalized.getParts(), rawTranscript);

        ListeningTest test = ListeningTest.builder()
                .owner(user)
                .title(normalized.getTitle())
                .visibility(ListeningTestVisibility.PRIVATE)
                .status(ListeningTestStatus.PENDING_REVIEW)
                .sourceType(sourceType)
                .sourceFileName(sourceFileName)
                .audioMode(effectiveMode)
                .audioUrl(storedGlobalAudioUrl)
                .audioDurationSeconds(normalized.getAudioDurationSeconds())
                .partCount(normalized.getParts().size())
                .totalQuestions(normalized.getTotalQuestions())
                .recommendedTimeMinutes(normalized.getRecommendedTimeMinutes())
                .answerSource(normalized.getAnswerSource())
                .transcriptStatus(transcriptStatus)
                .partsJson(writeJson(normalized.getParts()))
                .questionGroupsJson(writeJson(normalized.getQuestionGroups()))
                .answerKeyJson(writeJson(normalized.getAnswerKey()))
                .questionTypeTags(normalized.getQuestionTypeTags())
                .build();

        ListeningTest saved = listeningTestRepository.save(test);

        // Dispatch async transcription via RabbitMQ if requested and no transcript exists
        if (autoTranscribe && transcriptStatus == ListeningTranscriptStatus.NONE) {
            dispatchTranscriptionQuietly(saved);
        }

        return buildVerificationSummary(saved);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true)
    })
    public ListeningStructureVerificationDto uploadPastedText(ListeningPasteUploadRequestDto req, User user) {
        return uploadTestFiles(
                null,
                req.getRawText(),
                null,
                req.getAudioUrl(),
                null,
                null,
                req.getPartAudioUrls(),
                req.getTitle(),
                req.getAudioMode(),
                req.getAudioDurationSeconds(),
                req.getRawTranscript(),
                req.getRawAnswerKey(),
                Boolean.TRUE.equals(req.getAutoTranscribe()),
                user);
    }

    @Transactional
    @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true)
    public ListeningStructureVerificationDto triggerTranscription(UUID testId, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        dispatchTranscriptionQuietly(test);
        return buildVerificationSummary(test);
    }

    @Transactional(readOnly = true)
    public ListeningStructureVerificationDto getVerificationSummary(UUID testId, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureCanReadTest(test, user);
        return buildVerificationSummary(test);
    }

    @Transactional(readOnly = true)
    public ListeningTestDetailDto getTestDetail(UUID testId, User user, boolean includeAnswers) {
        ListeningTest test = findTestOrThrow(testId);
        ensureCanReadTest(test, user);
        boolean owner = isOwnerOrAdmin(test, user);
        return ListeningTestDetailDto.builder()
                .id(test.getId())
                .title(test.getTitle())
                .visibility(test.getVisibility())
                .status(test.getStatus())
                .sourceType(test.getSourceType())
                .sourceFileName(test.getSourceFileName())
                .audioMode(test.getAudioMode())
                .audioUrl(test.getAudioUrl())
                .audioDurationSeconds(test.getAudioDurationSeconds())
                .partCount(test.getPartCount())
                .totalQuestions(test.getTotalQuestions())
                .recommendedTimeMinutes(test.getRecommendedTimeMinutes())
                .answerSource(test.getAnswerSource())
                .transcriptStatus(test.getTranscriptStatus())
                .owner(owner)
                .parts(readParts(test))
                .questionGroups(readQuestionGroups(test))
                .answerKey(includeAnswers && owner ? readAnswerKey(test) : null)
                .category(test.getCategory())
                .cefrLevel(test.getCefrLevel())
                .createdAt(test.getCreatedAt())
                .build();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_CATEGORIES_CACHE, allEntries = true)
    })
    public ListeningStructureVerificationDto updateTest(UUID testId, ListeningTestUpdateRequestDto req, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);

        List<ListeningPartDto> parts = req.getParts() != null ? req.getParts() : readParts(test);
        List<ListeningQuestionGroupDto> groups = req.getQuestionGroups() != null ? req.getQuestionGroups() : readQuestionGroups(test);
        List<ListeningAnswerSpecDto> answers = req.getAnswerKey() != null ? req.getAnswerKey() : readAnswerKey(test);
        ListeningAudioMode audioMode = req.getAudioMode() != null ? req.getAudioMode() : test.getAudioMode();
        String audioUrl = req.getAudioUrl() != null ? req.getAudioUrl() : test.getAudioUrl();
        int duration = req.getAudioDurationSeconds() != null ? req.getAudioDurationSeconds() : test.getAudioDurationSeconds();

        ListeningParsedStructureValidator.NormalizedListeningTest normalized =
                structureValidator.normalize(
                        StringUtils.isNotBlank(req.getTitle()) ? req.getTitle() : test.getTitle(),
                        audioMode,
                        audioUrl,
                        duration,
                        parts,
                        groups,
                        answers,
                        null);

        test.setTitle(normalized.getTitle());
        test.setAudioMode(normalized.getAudioMode());
        test.setAudioUrl(normalized.getAudioUrl());
        test.setAudioDurationSeconds(normalized.getAudioDurationSeconds());
        test.setPartCount(normalized.getParts().size());
        test.setTotalQuestions(normalized.getTotalQuestions());
        test.setRecommendedTimeMinutes(normalized.getRecommendedTimeMinutes());
        test.setPartsJson(writeJson(normalized.getParts()));
        test.setQuestionGroupsJson(writeJson(normalized.getQuestionGroups()));
        test.setAnswerKeyJson(writeJson(normalized.getAnswerKey()));
        test.setQuestionTypeTags(normalized.getQuestionTypeTags());
        if (req.getCategory() != null) {
            test.setCategory(StringUtils.trimToNull(req.getCategory()));
        }
        if (req.getCefrLevel() != null) {
            test.setCefrLevel(StringUtils.trimToNull(req.getCefrLevel()));
        }
        if (req.getAnswerKey() != null) {
            test.setAnswerSource(normalized.getAnswerKey().isEmpty()
                    ? ListeningAnswerSource.MISSING
                    : ListeningAnswerSource.USER_PROVIDED);
        }
        if (normalized.getParts().stream().anyMatch(p -> p.getTranscriptSegments() != null && !p.getTranscriptSegments().isEmpty())) {
            test.setTranscriptStatus(ListeningTranscriptStatus.READY);
        }

        ListeningTest saved = listeningTestRepository.save(test);
        return buildVerificationSummary(saved);
    }

    @Transactional
    @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true)
    public ListeningDiagramAssetDto uploadDiagramImage(UUID testId, int partNumber, String caption, MultipartFile file, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        if (file == null || file.isEmpty()) {
            throw new ParroTalkException(ErrorCode.LISTENING_EMPTY_CONTENT);
        }
        if (file.getSize() > MAX_DIAGRAM_FILE_BYTES) {
            throw new ParroTalkException(
                    "Diagram image exceeds maximum allowed size of 5 MB.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        String rawContentType = StringUtils.defaultIfBlank(file.getContentType(), "")
                .toLowerCase(Locale.ROOT);
        String contentType = rawContentType.contains(";")
                ? rawContentType.substring(0, rawContentType.indexOf(';')).trim()
                : rawContentType.trim();
        if (!ALLOWED_DIAGRAM_CONTENT_TYPES.contains(contentType)) {
            throw new ParroTalkException(
                    "Unsupported diagram image type. Use PNG, JPEG, WEBP, or SVG.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        String imageDataUrl;
        try {
            imageDataUrl = "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(file.getBytes());
        } catch (Exception e) {
            throw new ParroTalkException("Failed to read diagram image.", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST);
        }

        ListeningDiagramAssetDto diagram = ListeningDiagramAssetDto.builder()
                .id("diag-" + UUID.randomUUID().toString().substring(0, 8))
                .caption(StringUtils.defaultIfBlank(caption, file.getOriginalFilename()))
                .imageDataUrl(imageDataUrl)
                .hotspots(new ArrayList<>())
                .build();

        List<ListeningPartDto> parts = readParts(test);
        ListeningPartDto target = parts.stream()
                .filter(p -> p.getPartNumber() == partNumber)
                .findFirst()
                .orElse(parts.get(0));
        if (target.getDiagrams() == null) {
            target.setDiagrams(new ArrayList<>());
        }
        target.getDiagrams().add(diagram);
        test.setPartsJson(writeJson(parts));
        listeningTestRepository.save(test);
        return diagram;
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true)
    })
    public ListeningStructureVerificationDto confirmTest(UUID testId, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        test.setStatus(ListeningTestStatus.READY);
        return buildVerificationSummary(listeningTestRepository.save(test));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_CATEGORIES_CACHE, allEntries = true)
    })
    public void deleteTest(UUID testId, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        listeningSessionRepository.softDeleteByTestId(testId);
        listeningTestRepository.softDeleteById(testId);
    }

    @Transactional
    @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true)
    public ListeningStructureVerificationDto parseAndAttachAnswers(
            UUID testId,
            ListeningParseAnswersRequestDto request,
            User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        List<ListeningAnswerSpecDto> answers = parserAiService.parseAnswerKeyText(request.getRawAnswerKey(), user);
        test.setAnswerKeyJson(writeJson(answers));
        test.setAnswerSource(answers.isEmpty() ? ListeningAnswerSource.MISSING : ListeningAnswerSource.USER_PROVIDED);
        return buildVerificationSummary(listeningTestRepository.save(test));
    }

    @Transactional
    @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true)
    public ListeningStructureVerificationDto generateAnswersWithAi(UUID testId, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureOwnerOrAdmin(test, user);
        List<ListeningPartDto> parts = readParts(test);
        List<ListeningQuestionGroupDto> allGroups = readQuestionGroups(test);
        List<ListeningAnswerSpecDto> solved = new ArrayList<>();
        for (ListeningPartDto part : parts) {
            List<ListeningQuestionGroupDto> partGroups = allGroups.stream()
                    .filter(g -> g.getPartNumber() == part.getPartNumber())
                    .toList();
            if (!partGroups.isEmpty()) {
                solved.addAll(parserAiService.solveAnswersFromTranscript(part, partGroups, user));
            }
        }
        List<ListeningAnswerSpecDto> normalized = structureValidator.normalizeAnswerKey(solved);
        test.setAnswerKeyJson(writeJson(normalized));
        test.setAnswerSource(normalized.isEmpty() ? ListeningAnswerSource.MISSING : ListeningAnswerSource.AI_GENERATED);
        return buildVerificationSummary(listeningTestRepository.save(test));
    }

    @Transactional
    public ListeningAnswerSpecDto explainQuestion(UUID testId, int questionNumber, User user) {
        ListeningTest test = findTestOrThrow(testId);
        ensureCanReadTest(test, user);

        List<ListeningQuestionGroupDto> groups = readQuestionGroups(test);
        ListeningQuestionGroupDto targetGroup = null;
        ListeningQuestionItemDto targetItem = null;
        for (ListeningQuestionGroupDto g : groups) {
            for (ListeningQuestionItemDto q : g.getQuestions()) {
                if (q.getQuestionNumber() == questionNumber) {
                    targetGroup = g;
                    targetItem = q;
                    break;
                }
            }
            if (targetItem != null) break;
        }
        if (targetGroup == null || targetItem == null) {
            throw new ParroTalkException("Question not found.", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.NOT_FOUND);
        }

        final int pNum = targetGroup.getPartNumber();
        ListeningPartDto part = readParts(test).stream()
                .filter(p -> p.getPartNumber() == pNum)
                .findFirst()
                .orElseThrow(() -> new ParroTalkException(ErrorCode.LISTENING_TEST_NOT_FOUND));

        List<ListeningAnswerSpecDto> keyList = new ArrayList<>(readAnswerKey(test));
        ListeningAnswerSpecDto existing = keyList.stream()
                .filter(a -> a.getQuestionNumber() == questionNumber)
                .findFirst()
                .orElse(null);

        if (existing != null && StringUtils.isNotBlank(existing.getExplanationVn())
                && StringUtils.isNotBlank(existing.getEvidenceQuote())) {
            return existing;
        }

        ListeningAnswerSpecDto explained = parserAiService.explainSingleQuestion(part, targetGroup, targetItem, existing, user);
        keyList.removeIf(a -> a.getQuestionNumber() == questionNumber);
        keyList.add(explained);
        test.setAnswerKeyJson(writeJson(structureValidator.normalizeAnswerKey(keyList)));
        listeningTestRepository.save(test);
        return explained;
    }

    public ListeningContextualLookupResponseDto contextualLookup(
            ListeningContextualLookupRequestDto request,
            User user) {
        return parserAiService.lookupContextualMeaning(request, user);
    }

    @Transactional
    public ListeningSessionResponseDto startSession(ListeningStartSessionRequestDto req, User user) {
        ListeningTest test = findTestOrThrow(req.getTestId());
        ensureCanReadTest(test, user);

        if (test.getStatus() == ListeningTestStatus.PENDING_REVIEW && isOwnerOrAdmin(test, user)) {
            test.setStatus(ListeningTestStatus.READY);
            listeningTestRepository.save(test);
        }

        List<ListeningPartDto> allParts = readParts(test);
        Set<Integer> availablePartNums = new LinkedHashSet<>();
        for (ListeningPartDto p : allParts) {
            availablePartNums.add(p.getPartNumber());
        }

        List<Integer> selectedParts = new ArrayList<>();
        if (req.getSelectedPartNumbers() == null || req.getSelectedPartNumbers().isEmpty()) {
            selectedParts.addAll(availablePartNums);
        } else {
            for (Integer pNum : req.getSelectedPartNumbers()) {
                if (pNum != null && availablePartNums.contains(pNum) && !selectedParts.contains(pNum)) {
                    selectedParts.add(pNum);
                }
            }
        }
        if (selectedParts.isEmpty()) {
            throw new ParroTalkException("No valid parts selected for this listening test.",
                    ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST);
        }
        selectedParts.sort(Integer::compareTo);

        int selectedAudioSec = allParts.stream()
                .filter(p -> selectedParts.contains(p.getPartNumber()))
                .mapToInt(p -> p.getDurationSeconds() != null && p.getDurationSeconds() > 0 ? p.getDurationSeconds() : 0)
                .sum();
        if (selectedAudioSec <= 0) {
            selectedAudioSec = test.getAudioDurationSeconds() > 0
                    ? (int) Math.round(test.getAudioDurationSeconds() * ((double) selectedParts.size() / Math.max(1, allParts.size())))
                    : selectedParts.size() * 450;
        }

        ListeningPracticeMode mode = req.getMode();
        ListeningTimerMode timerMode;
        Integer timeLimitSeconds;
        if (mode == ListeningPracticeMode.EXAM) {
            timerMode = ListeningTimerMode.COUNTDOWN;
            timeLimitSeconds = selectedAudioSec + EXAM_POST_AUDIO_CHECK_SECONDS;
        } else {
            timerMode = req.getTimerMode() != null ? req.getTimerMode() : ListeningTimerMode.COUNTUP;
            if (timerMode == ListeningTimerMode.COUNTDOWN) {
                int mins = req.getCustomTimeMinutes() != null
                        ? Math.max(1, Math.min(180, req.getCustomTimeMinutes()))
                        : Math.max(5, (int) Math.ceil((selectedAudioSec + EXAM_POST_AUDIO_CHECK_SECONDS) / 60.0));
                timeLimitSeconds = mins * 60;
            } else {
                timeLimitSeconds = null;
            }
        }

        ListeningSession session = ListeningSession.builder()
                .user(user)
                .test(test)
                .mode(mode)
                .timerMode(timerMode)
                .selectedPartsJson(writeJson(selectedParts))
                .timeLimitSeconds(timeLimitSeconds)
                .elapsedSeconds(0)
                .audioPositionSeconds(0.0)
                .activePartNumber(selectedParts.get(0))
                .audioCompleted(false)
                .status(ListeningSessionStatus.IN_PROGRESS)
                .userAnswersJson("{}")
                .reviewFlagsJson("[]")
                .highlightsJson("[]")
                .freeNotesJson("[]")
                .uiPreferencesJson(writeJson(ListeningUiPreferencesDto.builder().build()))
                .build();

        return toSessionResponse(listeningSessionRepository.save(session));
    }

    @Transactional(readOnly = true)
    public PageResponse<ListeningSessionSummaryDto> listMySessions(User user, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<ListeningSession> sessionPage = listeningSessionRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), pageable);
        List<ListeningSessionSummaryDto> content = sessionPage.getContent().stream().map(this::toSessionSummary).toList();
        return PageResponse.<ListeningSessionSummaryDto>builder()
                .content(content)
                .page(sessionPage.getNumber())
                .size(sessionPage.getSize())
                .totalElements(sessionPage.getTotalElements())
                .totalPages(sessionPage.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ListeningSessionSummaryDto> listActiveSessions(User user) {
        return listeningSessionRepository
                .findTop5ByUserIdAndStatusOrderByUpdatedAtDesc(user.getId(), ListeningSessionStatus.IN_PROGRESS)
                .stream()
                .map(this::toSessionSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public ListeningSessionResponseDto getSession(UUID sessionId, User user) {
        ListeningSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);
        return toSessionResponse(session);
    }

    @Transactional
    public ListeningSessionResponseDto saveSessionProgress(UUID sessionId, ListeningSessionSaveRequestDto req, User user) {
        ListeningSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);
        if (session.getStatus() == ListeningSessionStatus.SUBMITTED) {
            throw new ParroTalkException(ErrorCode.LISTENING_SESSION_ALREADY_SUBMITTED);
        }
        applySavePayload(session, req);
        return toSessionResponse(listeningSessionRepository.save(session));
    }

    @Transactional
    public ListeningSessionResponseDto submitSession(UUID sessionId, ListeningSessionSaveRequestDto finalState, User user) {
        ListeningSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);
        if (session.getStatus() == ListeningSessionStatus.SUBMITTED) {
            return toSessionResponse(session);
        }
        if (finalState != null) {
            applySavePayload(session, finalState);
        }

        ListeningTest test = session.getTest();
        List<Integer> selectedParts = readSelectedParts(session);
        List<ListeningQuestionGroupDto> activeGroups = readQuestionGroups(test).stream()
                .filter(g -> selectedParts.contains(g.getPartNumber()))
                .toList();
        List<ListeningAnswerSpecDto> answerKey = readAnswerKey(test);
        Map<String, String> userAnswers = readUserAnswers(session);

        ListeningGradingResultDto grading = answerGrader.grade(activeGroups, answerKey, userAnswers);

        session.setStatus(ListeningSessionStatus.SUBMITTED);
        session.setCorrectCount(grading.getCorrectCount());
        session.setTotalQuestions(grading.getTotalQuestions());
        session.setAccuracyPercent(grading.getAccuracyPercent());
        session.setEstimatedBand(grading.getEstimatedBand());
        session.setGradingResultJson(writeJson(grading));
        session.setSubmittedAt(LocalDateTime.now());

        ListeningSession saved = listeningSessionRepository.save(session);
        if (user != null) {
            learningActivityService.recordCompletedLesson(user.getId(), grading.getAccuracyPercent());
        }
        return toSessionResponse(saved);
    }

    private void applySavePayload(ListeningSession session, ListeningSessionSaveRequestDto req) {
        if (req == null) return;
        if (req.getUserAnswers() != null) {
            session.setUserAnswersJson(writeJson(req.getUserAnswers()));
        }
        if (req.getReviewFlags() != null) {
            session.setReviewFlagsJson(writeJson(req.getReviewFlags()));
        }
        if (req.getHighlights() != null) {
            session.setHighlightsJson(writeJson(req.getHighlights()));
        }
        if (req.getFreeNotes() != null) {
            session.setFreeNotesJson(writeJson(req.getFreeNotes()));
        }
        if (req.getUiPreferences() != null) {
            session.setUiPreferencesJson(writeJson(req.getUiPreferences()));
        }
        if (req.getElapsedSeconds() != null && req.getElapsedSeconds() >= 0) {
            session.setElapsedSeconds(req.getElapsedSeconds());
        }
        if (req.getAudioPositionSeconds() != null && req.getAudioPositionSeconds() >= 0) {
            session.setAudioPositionSeconds(req.getAudioPositionSeconds());
        }
        if (req.getActivePartNumber() != null && req.getActivePartNumber() > 0) {
            session.setActivePartNumber(req.getActivePartNumber());
        }
        if (req.getAudioCompleted() != null) {
            session.setAudioCompleted(req.getAudioCompleted());
        }
    }

    private ListeningTranscriptStatus resolveInitialTranscriptStatus(List<ListeningPartDto> parts, String rawTranscript) {
        boolean hasSegments = parts.stream().anyMatch(p -> p.getTranscriptSegments() != null && !p.getTranscriptSegments().isEmpty());
        if (hasSegments) {
            return ListeningTranscriptStatus.READY;
        }
        if (StringUtils.isNotBlank(rawTranscript) && !parts.isEmpty()) {
            parts.get(0).setTranscriptSegments(List.of(
                    ListeningTranscriptSegmentDto.builder()
                            .id("p" + parts.get(0).getPartNumber() + "-raw-1")
                            .text(rawTranscript.trim())
                            .startTime(0.0)
                            .endTime(Math.max(10.0, parts.get(0).getDurationSeconds() != null ? parts.get(0).getDurationSeconds() : 60.0))
                            .build()
            ));
            return ListeningTranscriptStatus.READY;
        }
        return ListeningTranscriptStatus.NONE;
    }

    private void dispatchTranscriptionQuietly(ListeningTest test) {
        boolean dispatched = false;
        try {
            if (test.getAudioMode() == ListeningAudioMode.SINGLE_COMBINED && StringUtils.isNotBlank(test.getAudioUrl())) {
                audioTaskProducer.sendListeningTranscriptionTask(test.getId(), null, test.getAudioUrl());
                dispatched = true;
            } else {
                for (ListeningPartDto part : readParts(test)) {
                    if (StringUtils.isNotBlank(part.getAudioUrl())) {
                        audioTaskProducer.sendListeningTranscriptionTask(test.getId(), part.getPartNumber(), part.getAudioUrl());
                        dispatched = true;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Could not dispatch Listening transcription task for test {}: {}", test.getId(), e.getMessage());
        }
        if (dispatched) {
            test.setTranscriptStatus(ListeningTranscriptStatus.PROCESSING);
            listeningTestRepository.save(test);
        }
    }

    private String storeMediaFile(MultipartFile file, String publicId) {
        return storageService.store(file, publicId);
    }

    private void validateAudioFile(MultipartFile file) {
        String name = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        boolean ok = SUPPORTED_AUDIO_EXTENSIONS.stream().anyMatch(name::endsWith);
        if (!ok) {
            throw new ParroTalkException(ErrorCode.LISTENING_AUDIO_UNSUPPORTED);
        }
    }

    private void enforceUploadQuota(User user) {
        if (user == null || user.getRole() == Role.ADMIN) {
            return;
        }
        int limit = user.getRole() == Role.PRO_USER ? proUserDailyUploadLimit : userDailyUploadLimit;
        long used = listeningTestRepository.countUploadsByOwnerSince(user.getId(), LocalDateTime.now().minusDays(1));
        if (used >= limit) {
            throw new RateLimitExceededException(ONE_DAY_SECONDS, ErrorCode.LISTENING_UPLOAD_LIMIT_EXCEEDED);
        }
    }

    private ListeningTest findTestOrThrow(UUID id) {
        return listeningTestRepository.findById(id)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.LISTENING_TEST_NOT_FOUND));
    }

    private ListeningSession findSessionOrThrow(UUID id) {
        return listeningSessionRepository.findWithTestById(id)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.LISTENING_SESSION_NOT_FOUND));
    }

    private boolean isOwnerOrAdmin(ListeningTest test, User user) {
        if (user == null) return false;
        if (user.getRole() == Role.ADMIN) return true;
        return test.getOwner() != null && Objects.equals(test.getOwner().getId(), user.getId());
    }

    private void ensureOwnerOrAdmin(ListeningTest test, User user) {
        if (!isOwnerOrAdmin(test, user)) {
            throw new ParroTalkException(ErrorCode.LISTENING_FORBIDDEN);
        }
    }

    private void ensureCanReadTest(ListeningTest test, User user) {
        if (test.getVisibility() == ListeningTestVisibility.PUBLIC) {
            return;
        }
        ensureOwnerOrAdmin(test, user);
    }

    private void ensureCanAccessSession(ListeningSession session, User user) {
        if (user == null) {
            throw new ParroTalkException(ErrorCode.UNAUTHORIZED);
        }
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        if (session.getUser() == null || !Objects.equals(session.getUser().getId(), user.getId())) {
            throw new ParroTalkException(ErrorCode.LISTENING_FORBIDDEN);
        }
    }

    public ListeningStructureVerificationDto buildVerificationSummary(ListeningTest test) {
        List<ListeningPartDto> parts = readParts(test);
        List<ListeningQuestionGroupDto> groups = readQuestionGroups(test);
        List<ListeningAnswerSpecDto> answers = readAnswerKey(test);

        List<ListeningStructureVerificationDto.PartSummary> partSummaries = parts.stream()
                .map(p -> ListeningStructureVerificationDto.PartSummary.builder()
                        .partNumber(p.getPartNumber())
                        .title(p.getTitle())
                        .hasAudio(StringUtils.isNotBlank(p.getAudioUrl()) || StringUtils.isNotBlank(test.getAudioUrl()))
                        .audioStartSec(p.getAudioStartSec())
                        .audioEndSec(p.getAudioEndSec())
                        .durationSeconds(p.getDurationSeconds() != null ? p.getDurationSeconds() : 0)
                        .transcriptSegmentCount(p.getTranscriptSegments() != null ? p.getTranscriptSegments().size() : 0)
                        .hasDiagrams(p.getDiagrams() != null && !p.getDiagrams().isEmpty())
                        .build())
                .toList();

        List<ListeningStructureVerificationDto.GroupSummary> groupSummaries = groups.stream()
                .map(g -> ListeningStructureVerificationDto.GroupSummary.builder()
                        .groupId(g.getGroupId())
                        .partNumber(g.getPartNumber())
                        .questionType(g.getQuestionType())
                        .startQuestion(g.getStartQuestion())
                        .endQuestion(g.getEndQuestion())
                        .questionCount(g.getQuestions().size())
                        .instructionPreview(StringUtils.abbreviate(StringUtils.defaultString(g.getInstruction()), 90))
                        .build())
                .toList();

        return ListeningStructureVerificationDto.builder()
                .testId(test.getId())
                .title(test.getTitle())
                .visibility(test.getVisibility())
                .status(test.getStatus())
                .sourceType(test.getSourceType())
                .sourceFileName(test.getSourceFileName())
                .audioMode(test.getAudioMode())
                .audioUrl(test.getAudioUrl())
                .audioDurationSeconds(test.getAudioDurationSeconds())
                .partCount(test.getPartCount())
                .totalQuestions(test.getTotalQuestions())
                .recommendedTimeMinutes(test.getRecommendedTimeMinutes())
                .answerSource(test.getAnswerSource())
                .transcriptStatus(test.getTranscriptStatus())
                .answeredCount(answers.size())
                .questionTypeTags(listeningTestMapper.parseTagsList(test.getQuestionTypeTags()))
                .partSummaries(partSummaries)
                .questionGroupSummaries(groupSummaries)
                .build();
    }

    private ListeningSessionResponseDto toSessionResponse(ListeningSession session) {
        ListeningTest test = session.getTest();
        List<Integer> selectedParts = readSelectedParts(session);
        boolean submitted = session.getStatus() == ListeningSessionStatus.SUBMITTED;
        boolean hideTranscript = session.getMode() == ListeningPracticeMode.EXAM && !submitted;

        List<ListeningPartDto> filteredParts = readParts(test).stream()
                .filter(p -> selectedParts.contains(p.getPartNumber()))
                .map(p -> ListeningPartDto.builder()
                        .partNumber(p.getPartNumber())
                        .title(p.getTitle())
                        .subtitle(p.getSubtitle())
                        .audioUrl(p.getAudioUrl() != null ? p.getAudioUrl() : test.getAudioUrl())
                        .audioStartSec(p.getAudioStartSec())
                        .audioEndSec(p.getAudioEndSec())
                        .durationSeconds(p.getDurationSeconds())
                        // Strip transcript while EXAM mode is IN_PROGRESS to prevent cheating
                        .transcriptSegments(hideTranscript ? List.of() : p.getTranscriptSegments())
                        .diagrams(p.getDiagrams())
                        .build())
                .toList();

        List<ListeningQuestionGroupDto> filteredGroups = readQuestionGroups(test).stream()
                .filter(g -> selectedParts.contains(g.getPartNumber()))
                .toList();

        return ListeningSessionResponseDto.builder()
                .sessionId(session.getId())
                .testId(test.getId())
                .testTitle(test.getTitle())
                .audioMode(test.getAudioMode())
                .audioUrl(test.getAudioUrl())
                .audioDurationSeconds(test.getAudioDurationSeconds())
                .answerSource(test.getAnswerSource())
                .transcriptStatus(test.getTranscriptStatus())
                .mode(session.getMode())
                .timerMode(session.getTimerMode())
                .selectedParts(selectedParts)
                .timeLimitSeconds(session.getTimeLimitSeconds())
                .elapsedSeconds(session.getElapsedSeconds())
                .audioPositionSeconds(session.getAudioPositionSeconds())
                .activePartNumber(session.getActivePartNumber())
                .audioCompleted(session.isAudioCompleted())
                .status(session.getStatus())
                .parts(filteredParts)
                .questionGroups(filteredGroups)
                .userAnswers(readUserAnswers(session))
                .reviewFlags(readReviewFlags(session))
                .highlights(readHighlights(session))
                .freeNotes(readFreeNotes(session))
                .uiPreferences(readUiPreferences(session))
                .correctCount(session.getCorrectCount())
                .totalQuestions(session.getTotalQuestions())
                .accuracyPercent(session.getAccuracyPercent())
                .estimatedBand(session.getEstimatedBand())
                .gradingResult(submitted ? readGradingResult(session) : null)
                .answerKey(submitted ? readAnswerKey(test) : null)
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .submittedAt(session.getSubmittedAt())
                .build();
    }

    private ListeningSessionSummaryDto toSessionSummary(ListeningSession session) {
        return ListeningSessionSummaryDto.builder()
                .sessionId(session.getId())
                .testId(session.getTest().getId())
                .testTitle(session.getTest().getTitle())
                .mode(session.getMode())
                .timerMode(session.getTimerMode())
                .selectedParts(readSelectedParts(session))
                .elapsedSeconds(session.getElapsedSeconds())
                .timeLimitSeconds(session.getTimeLimitSeconds())
                .status(session.getStatus())
                .correctCount(session.getCorrectCount())
                .totalQuestions(session.getTotalQuestions())
                .accuracyPercent(session.getAccuracyPercent())
                .estimatedBand(session.getEstimatedBand())
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .submittedAt(session.getSubmittedAt())
                .build();
    }

    public List<ListeningPartDto> readParts(ListeningTest test) {
        return readJson(test.getPartsJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private List<ListeningQuestionGroupDto> readQuestionGroups(ListeningTest test) {
        return readJson(test.getQuestionGroupsJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private List<ListeningAnswerSpecDto> readAnswerKey(ListeningTest test) {
        return readJson(test.getAnswerKeyJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private List<Integer> readSelectedParts(ListeningSession session) {
        return readJson(session.getSelectedPartsJson(), new TypeReference<>() {}, List.of(1));
    }

    private Map<String, String> readUserAnswers(ListeningSession session) {
        return readJson(session.getUserAnswersJson(), new TypeReference<>() {}, new LinkedHashMap<>());
    }

    private List<Integer> readReviewFlags(ListeningSession session) {
        return readJson(session.getReviewFlagsJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private List<ListeningAnnotationDto> readHighlights(ListeningSession session) {
        return readJson(session.getHighlightsJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private List<ListeningFreeNoteDto> readFreeNotes(ListeningSession session) {
        return readJson(session.getFreeNotesJson(), new TypeReference<>() {}, new ArrayList<>());
    }

    private ListeningUiPreferencesDto readUiPreferences(ListeningSession session) {
        return readJson(session.getUiPreferencesJson(), new TypeReference<>() {}, ListeningUiPreferencesDto.builder().build());
    }

    private ListeningGradingResultDto readGradingResult(ListeningSession session) {
        return readJson(session.getGradingResultJson(), new TypeReference<>() {}, null);
    }

    private <T> T readJson(String json, TypeReference<T> ref, T fallback) {
        if (StringUtils.isBlank(json)) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, ref);
        } catch (JsonProcessingException e) {
            log.warn("Failed to parse JSON payload: {}", e.getMessage());
            return fallback;
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize JSON payload", e);
        }
    }
}
