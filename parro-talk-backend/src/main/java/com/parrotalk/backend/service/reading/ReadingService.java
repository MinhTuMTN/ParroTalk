package com.parrotalk.backend.service.reading;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.reading.ReadingAnnotationDto;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingCategoryCountDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupRequestDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupResponseDto;
import com.parrotalk.backend.dto.reading.ReadingGradingResultDto;
import com.parrotalk.backend.dto.reading.ReadingParseAnswersRequestDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingPasteUploadRequestDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionResultDto;
import com.parrotalk.backend.dto.reading.ReadingSessionResponseDto;
import com.parrotalk.backend.dto.reading.ReadingSessionSaveRequestDto;
import com.parrotalk.backend.dto.reading.ReadingSessionSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingStartSessionRequestDto;
import com.parrotalk.backend.dto.reading.ReadingStructureVerificationDto;
import com.parrotalk.backend.dto.reading.ReadingTestDetailDto;
import com.parrotalk.backend.dto.reading.ReadingTestListRequestDto;
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingTestUpdateRequestDto;
import com.parrotalk.backend.dto.reading.ReadingUiPreferencesDto;
import com.parrotalk.backend.entity.ReadingSession;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.mapper.ReadingTestMapper;
import com.parrotalk.backend.repository.ReadingSessionRepository;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.service.UserLearningActivityService;
import com.parrotalk.backend.util.LikePatternUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Core application service for IELTS Reading test management, AI document parsing,
 * answer key generation/explanation, contextual lookup, and practice session lifecycle.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReadingService {

    /** Duration of one day in seconds for rate-limit responses */
    private static final long ONE_DAY_SECONDS = 86_400L;

    /** Daily reading test upload limit for standard users */
    @Value("${app.reading.upload-limit.standard:1}")
    private int userDailyUploadLimit;

    /** Daily reading test upload limit for Pro users */
    @Value("${app.reading.upload-limit.pro:30}")
    private int proUserDailyUploadLimit;

    /** Repository for reading test entities */
    private final ReadingTestRepository readingTestRepository;

    /** Repository for reading practice sessions */
    private final ReadingSessionRepository readingSessionRepository;

    /** Extractor for PDF, DOCX, and plain-text reading documents */
    private final ReadingDocumentExtractor documentExtractor;

    /** AI service for test structure parsing, answer solving, and contextual lookup */
    private final ReadingParserAiService parserAiService;

    /** Validator/normalizer for parsed reading test structures */
    private final ReadingParsedStructureValidator structureValidator;

    /** IELTS-authentic answer grading engine */
    private final ReadingAnswerGrader answerGrader;

    /** Service for recording daily user learning activity */
    private final UserLearningActivityService learningActivityService;

    /** JSON serializer/deserializer for embedded JSON columns */
    private final ObjectMapper objectMapper;

    /** Transaction template for short database transactions around AI calls */
    private final TransactionTemplate transactionTemplate;

    /** MapStruct mapper for reading test entities */
    private final ReadingTestMapper readingTestMapper;

    /**
     * Lists public, ready reading tests matching optional filter criteria.
     *
     * @param request query filter and pagination parameters
     * @return paginated reading test summaries
     */
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.READING_PUBLIC_TESTS_CACHE,
            key = "#request.testType + ':' + (#request.category != null ? #request.category.trim() : null) + ':' + (#request.cefrLevel != null ? #request.cefrLevel.trim().toUpperCase() : null) + ':' + #request.passageCount + ':' + #request.questionType + ':' + #request.page + ':' + #request.size",
            condition = "#request.search == null || #request.search.isBlank()")
    public PageResponse<ReadingTestSummaryDto> listPublicTests(ReadingTestListRequestDto request) {
        Pageable pageable = PageRequest.of(request.getPage(), request.getSize());
        Page<ReadingTestSummaryDto> resultPage = readingTestRepository.findPublicSummaries(request, pageable);
        return PageResponse.<ReadingTestSummaryDto>builder()
                .content(resultPage.getContent())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalElements(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .build();
    }

    /**
     * Lists distinct categories of public ready reading tests with counts,
     * optionally filtered by IELTS module type.
     *
     * @param testType optional IELTS module type filter
     * @return ordered list of category count DTOs
     */
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.READING_CATEGORIES_CACHE,
            key = "#testType == null ? 'ALL' : #testType.name()")
    public List<ReadingCategoryCountDto> listPublicCategories(ReadingTestType testType) {
        if (testType == null) {
            return readingTestRepository.findAllPublicCategoryCounts();
        }
        return readingTestRepository.findPublicCategoryCountsByTestType(testType);
    }

    /**
     * Lists paginated reading tests owned by the authenticated user.
     *
     * @param user authenticated user
     * @param page zero-based page index
     * @param size page size (1..50)
     * @return paginated user-owned test summaries
     */
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.READING_MY_TESTS_CACHE,
            key = "#user.id + ':' + #page + ':' + #size")
    public PageResponse<ReadingTestSummaryDto> listMyTests(User user, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<ReadingTestSummaryDto> resultPage = readingTestRepository.findOwnerSummaries(user.getId(), pageable);
        return PageResponse.<ReadingTestSummaryDto>builder()
                .content(resultPage.getContent())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalElements(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .build();
    }

    /**
     * Extracts and AI-parses an uploaded PDF, DOCX, or TXT file into a pending reading test.
     *
     * @param file         uploaded reading document
     * @param title        optional custom test title
     * @param testType     optional IELTS module type
     * @param rawAnswerKey optional raw answer key text
     * @param user         authenticated uploader
     * @return spoiler-free structure verification summary
     */
    @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true)
    public ReadingStructureVerificationDto uploadFile(
            MultipartFile file,
            String title,
            ReadingTestType testType,
            String rawAnswerKey,
            User user) {
        transactionTemplate.executeWithoutResult(status -> enforceDailyUploadQuota(user));

        ReadingDocumentExtractor.ExtractedDocument extracted = documentExtractor.extract(file);
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = parserAiService.parseDocument(
                extracted, title, testType, rawAnswerKey, user);

        return transactionTemplate.execute(status -> {
            ReadingTest saved = persistParsedTest(
                    normalized, extracted.getSourceType(), extracted.getOriginalFilename(), user);
            return toVerificationDto(saved);
        });
    }

    /**
     * AI-parses pasted raw reading text into a pending reading test.
     *
     * @param request pasted text upload request
     * @param user    authenticated uploader
     * @return spoiler-free structure verification summary
     */
    @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true)
    public ReadingStructureVerificationDto uploadPastedText(ReadingPasteUploadRequestDto request, User user) {
        transactionTemplate.executeWithoutResult(status -> enforceDailyUploadQuota(user));

        ReadingDocumentExtractor.ExtractedDocument extracted = documentExtractor.extractPlainText(
                request.getRawText(), ReadingSourceType.TEXT_PASTE, "pasted-reading.txt");
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = parserAiService.parseDocument(
                extracted, request.getTitle(), request.getTestType(), request.getRawAnswerKey(), user);

        return transactionTemplate.execute(status -> {
            ReadingTest saved = persistParsedTest(normalized, ReadingSourceType.TEXT_PASTE, null, user);
            return toVerificationDto(saved);
        });
    }

    /**
     * Retrieves the spoiler-free structure verification summary for a user-modifiable test.
     *
     * @param testId reading test ID
     * @param user   authenticated caller
     * @return structure verification summary
     */
    @Transactional(readOnly = true)
    public ReadingStructureVerificationDto getVerificationSummary(UUID testId, User user) {
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        return toVerificationDto(test);
    }

    /**
     * Retrieves full reading test details, exposing the answer key only when requested by the owner or admin.
     *
     * @param testId         reading test ID
     * @param user           authenticated caller
     * @param includeAnswers whether to include the answer key
     * @return detailed reading test DTO
     */
    @Transactional(readOnly = true)
    public ReadingTestDetailDto getTestDetail(UUID testId, User user, boolean includeAnswers) {
        ReadingTest test = findTestOrThrow(testId);
        ensureCanReadTest(test, user);

        boolean canSeeAnswers = includeAnswers && isOwnerOrAdmin(test, user);
        List<ReadingPassageDto> passages = readPassages(test);
        List<ReadingQuestionGroupDto> groups = readQuestionGroups(test);
        List<ReadingAnswerSpecDto> answers = canSeeAnswers ? readAnswerKey(test) : null;

        return ReadingTestDetailDto.builder()
                .id(test.getId())
                .title(test.getTitle())
                .testType(test.getTestType())
                .visibility(test.getVisibility())
                .status(test.getStatus())
                .sourceType(test.getSourceType())
                .sourceFileName(test.getSourceFileName())
                .passageCount(test.getPassageCount())
                .totalQuestions(test.getTotalQuestions())
                .recommendedTimeMinutes(test.getRecommendedTimeMinutes())
                .answerSource(test.getAnswerSource())
                .owner(isOwnerOrAdmin(test, user))
                .passages(passages)
                .questionGroups(groups)
                .answerKey(answers)
                .category(test.getCategory())
                .cefrLevel(test.getCefrLevel())
                .createdAt(test.getCreatedAt())
                .build();
    }

    /**
     * Updates a user-owned reading test's metadata, passages, question groups, and optional answer key.
     *
     * @param testId reading test ID
     * @param req    update request payload
     * @param user   authenticated caller
     * @return updated structure verification summary
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto updateTest(UUID testId, ReadingTestUpdateRequestDto req, User user) {
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);

        List<ReadingAnswerSpecDto> answersToNormalize = req.getAnswerKey() != null
                ? req.getAnswerKey()
                : readAnswerKey(test);

        ReadingParsedStructureValidator.NormalizedReadingTest normalized = structureValidator.normalize(
                req.getTitle(),
                req.getTestType() != null ? req.getTestType() : test.getTestType(),
                req.getPassages(),
                req.getQuestionGroups(),
                answersToNormalize,
                List.of());

        test.setTitle(normalized.getTitle());
        if (req.getCategory() != null) {
            test.setCategory(StringUtils.trimToNull(req.getCategory()));
        }
        if (req.getCefrLevel() != null) {
            String trimmedCefr = StringUtils.trimToNull(req.getCefrLevel());
            test.setCefrLevel(trimmedCefr != null ? trimmedCefr.toUpperCase(java.util.Locale.ROOT) : null);
        }
        test.setTestType(normalized.getTestType());
        if (req.getVisibility() != null && isAdmin(user)) {
            test.setVisibility(req.getVisibility());
        }
        test.setPassageCount(normalized.getPassages().size());
        test.setTotalQuestions(normalized.getTotalQuestions());
        test.setRecommendedTimeMinutes(req.getRecommendedTimeMinutes() != null
                ? Math.max(5, Math.min(180, req.getRecommendedTimeMinutes()))
                : normalized.getRecommendedTimeMinutes());
        test.setQuestionTypeTags(normalized.getQuestionTypeTags());
        test.setPassagesJson(writeJson(normalized.getPassages()));
        test.setQuestionGroupsJson(writeJson(normalized.getQuestionGroups()));

        if (req.getAnswerKey() != null) {
            List<ReadingAnswerSpecDto> cleanedAnswers = normalized.getAnswerKey();
            test.setAnswerKeyJson(writeJson(cleanedAnswers));
            if (cleanedAnswers.isEmpty()) {
                test.setAnswerSource(ReadingAnswerSource.MISSING);
            } else if (cleanedAnswers.stream().noneMatch(ReadingAnswerSpecDto::isAiGenerated)
                    || test.getAnswerSource() == ReadingAnswerSource.MISSING
                    || test.getAnswerSource() == ReadingAnswerSource.EXTRACTED) {
                test.setAnswerSource(ReadingAnswerSource.USER_PROVIDED);
            }
        }
        test.setStatus(ReadingTestStatus.READY);

        ReadingTest saved = readingTestRepository.save(test);
        return toVerificationDto(saved);
    }

    /**
     * Confirms a pending reading test and transitions its status to {@link ReadingTestStatus#READY}.
     *
     * @param testId reading test ID
     * @param user   authenticated caller
     * @return updated structure verification summary
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto confirmTest(UUID testId, User user) {
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        test.setStatus(ReadingTestStatus.READY);
        return toVerificationDto(readingTestRepository.save(test));
    }

    /**
     * Soft-deletes a user-owned reading test and all associated practice sessions.
     *
     * @param testId reading test ID
     * @param user   authenticated caller
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public void deleteTest(UUID testId, User user) {
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        readingSessionRepository.softDeleteByTestId(testId);
        readingTestRepository.softDeleteById(testId);
    }

    /**
     * Parses raw user-provided answer key text and merges it into the test's answer key.
     *
     * @param testId reading test ID
     * @param req    raw answer key text payload
     * @param user   authenticated caller
     * @return updated structure verification summary
     */
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto parseAndAttachAnswers(
            UUID testId,
            ReadingParseAnswersRequestDto req,
            User user) {
        List<ReadingQuestionGroupDto> groups = transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            ensureCanModifyTest(test, user);
            return readQuestionGroups(test);
        });

        List<ReadingAnswerSpecDto> parsedAnswers = parserAiService.parseUserProvidedAnswerKey(
                groups, req.getRawAnswerText(), user);

        if (parsedAnswers.isEmpty()) {
            throw new ParroTalkException(
                    "Could not detect any valid question answers from the provided text.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        return transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            ensureCanModifyTest(test, user);

            Map<Integer, ReadingAnswerSpecDto> merged = new LinkedHashMap<>();
            for (ReadingAnswerSpecDto existing : readAnswerKey(test)) {
                merged.put(existing.getQuestionNumber(), existing);
            }
            for (ReadingAnswerSpecDto spec : parsedAnswers) {
                merged.put(spec.getQuestionNumber(), spec);
            }

            List<ReadingAnswerSpecDto> finalList = new ArrayList<>(merged.values());
            finalList.sort(java.util.Comparator.comparingInt(ReadingAnswerSpecDto::getQuestionNumber));

            test.setAnswerKeyJson(writeJson(finalList));
            test.setAnswerSource(ReadingAnswerSource.USER_PROVIDED);
            return toVerificationDto(readingTestRepository.save(test));
        });
    }

    /**
     * Paired container of passages and question groups loaded inside a short read transaction.
     *
     * @param passages reading passages
     * @param groups   question groups
     * @author MinhTuMTN
     */
    private record PassagesAndGroups(List<ReadingPassageDto> passages, List<ReadingQuestionGroupDto> groups) {
    }

    /**
     * Generates an AI-solved answer key with evidence quotes for a user-owned reading test.
     *
     * @param testId reading test ID
     * @param user   authenticated caller
     * @return updated structure verification summary
     */
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto generateAnswersWithAi(UUID testId, User user) {
        PassagesAndGroups inputs = transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            ensureCanModifyTest(test, user);
            return new PassagesAndGroups(readPassages(test), readQuestionGroups(test));
        });

        List<ReadingAnswerSpecDto> solved = parserAiService.solveAnswersWithAi(
                inputs.passages(), inputs.groups(), user);

        return transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            ensureCanModifyTest(test, user);
            test.setAnswerKeyJson(writeJson(solved));
            test.setAnswerSource(ReadingAnswerSource.AI_GENERATED);
            return toVerificationDto(readingTestRepository.save(test));
        });
    }

    /**
     * Intermediate lookup result separating cached explanations from inputs needed for an AI call.
     *
     * @param cached        cached answer spec if already explained, or {@code null}
     * @param targetPassage passage containing the question's evidence
     * @param targetGroup   question group containing the question
     * @param targetItem    target question item
     * @param existing      existing answer spec, if any
     * @author MinhTuMTN
     */
    private record ExplainLookupResult(
            ReadingAnswerSpecDto cached,
            ReadingPassageDto targetPassage,
            ReadingQuestionGroupDto targetGroup,
            ReadingQuestionItemDto targetItem,
            ReadingAnswerSpecDto existing) {
    }

    /**
     * Returns a cached Vietnamese explanation and passage evidence for a question, or generates and caches one via AI.
     *
     * @param testId         reading test ID
     * @param questionNumber 1-based question number
     * @param user           authenticated caller
     * @return answer specification containing explanation and evidence quote
     */
    public ReadingAnswerSpecDto explainQuestion(UUID testId, int questionNumber, User user) {
        ExplainLookupResult prep = transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            boolean canExplain = isOwnerOrAdmin(test, user)
                    || readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                    testId, user.getId(), ReadingSessionStatus.SUBMITTED);
            if (!canExplain) {
                throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
            }

            List<ReadingAnswerSpecDto> answerKey = readAnswerKey(test);
            ReadingAnswerSpecDto existing = answerKey.stream()
                    .filter(a -> a.getQuestionNumber() == questionNumber)
                    .findFirst()
                    .orElse(null);

            if (existing != null
                    && StringUtils.isNotBlank(existing.getExplanationVn())
                    && StringUtils.isNotBlank(existing.getEvidenceQuote())) {
                return new ExplainLookupResult(existing, null, null, null, existing);
            }

            List<ReadingPassageDto> passages = readPassages(test);
            List<ReadingQuestionGroupDto> groups = readQuestionGroups(test);

            ReadingQuestionGroupDto targetGroup = null;
            ReadingQuestionItemDto targetItem = null;
            for (ReadingQuestionGroupDto g : groups) {
                for (ReadingQuestionItemDto item : g.getQuestions()) {
                    if (item.getQuestionNumber() == questionNumber) {
                        targetGroup = g;
                        targetItem = item;
                        break;
                    }
                }
                if (targetItem != null) break;
            }
            if (targetGroup == null || targetItem == null) {
                throw new ParroTalkException(
                        "Question " + questionNumber + " does not exist in this test.",
                        ErrorCode.VALIDATION_ERROR.name(),
                        HttpStatus.BAD_REQUEST);
            }

            final int pNum = targetGroup.getPassageNumber();
            ReadingPassageDto targetPassage = passages.stream()
                    .filter(p -> p.getPassageNumber() == pNum)
                    .findFirst()
                    .orElse(passages.get(0));

            return new ExplainLookupResult(null, targetPassage, targetGroup, targetItem, existing);
        });

        if (prep.cached() != null) {
            return prep.cached();
        }

        ReadingAnswerSpecDto explained = parserAiService.explainQuestionWithAi(
                prep.targetPassage(), prep.targetGroup(), prep.targetItem(), prep.existing(), user);

        return transactionTemplate.execute(status -> {
            ReadingTest test = findTestOrThrow(testId);
            Map<Integer, ReadingAnswerSpecDto> map = new LinkedHashMap<>();
            for (ReadingAnswerSpecDto spec : readAnswerKey(test)) {
                map.put(spec.getQuestionNumber(), spec);
            }
            map.put(questionNumber, explained);
            List<ReadingAnswerSpecDto> updated = new ArrayList<>(map.values());
            updated.sort(java.util.Comparator.comparingInt(ReadingAnswerSpecDto::getQuestionNumber));
            test.setAnswerKeyJson(writeJson(updated));
            readingTestRepository.save(test);
            return explained;
        });
    }

    /**
     * Looks up the contextual Vietnamese meaning and IELTS paraphrase of a selected passage phrase.
     *
     * @param req  lookup request payload
     * @param user authenticated caller
     * @return contextual lookup response
     */
    public ReadingContextualLookupResponseDto contextualLookup(ReadingContextualLookupRequestDto req, User user) {
        return parserAiService.lookupContextualMeaning(req, user);
    }

    /**
     * Initializes and persists a new IELTS Reading practice or exam session.
     *
     * @param req  session start configuration
     * @param user authenticated caller
     * @return initialized session response
     */
    @Transactional
    public ReadingSessionResponseDto startSession(ReadingStartSessionRequestDto req, User user) {
        ReadingTest test = findTestOrThrow(req.getTestId());
        ensureCanReadTest(test, user);

        List<ReadingPassageDto> allPassages = readPassages(test);
        Set<Integer> availablePassageNumbers = new LinkedHashSet<>();
        for (ReadingPassageDto p : allPassages) {
            availablePassageNumbers.add(p.getPassageNumber());
        }

        List<Integer> selectedPassages = new ArrayList<>();
        if (req.getSelectedPassageNumbers() == null || req.getSelectedPassageNumbers().isEmpty()) {
            selectedPassages.addAll(availablePassageNumbers);
        } else {
            for (Integer pNum : req.getSelectedPassageNumbers()) {
                if (pNum != null && availablePassageNumbers.contains(pNum) && !selectedPassages.contains(pNum)) {
                    selectedPassages.add(pNum);
                }
            }
        }
        if (selectedPassages.isEmpty()) {
            throw new ParroTalkException(
                    "No valid passages selected for this reading test.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        selectedPassages.sort(Integer::compareTo);

        if (Boolean.TRUE.equals(req.getReplaceExisting())) {
            readingSessionRepository.hardDeleteInProgressByUserIdAndTestId(user.getId(), test.getId());
        } else if (readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS)) {
            throw new ParroTalkException(ErrorCode.READING_ACTIVE_SESSION_EXISTS);
        }

        if (test.getStatus() == ReadingTestStatus.PENDING_REVIEW && isOwnerOrAdmin(test, user)) {
            test.setStatus(ReadingTestStatus.READY);
            test = readingTestRepository.save(test);
        }

        ReadingPracticeMode mode = req.getMode();
        ReadingTimerMode timerMode;
        Integer timeLimitSeconds;

        if (mode == ReadingPracticeMode.EXAM) {
            timerMode = ReadingTimerMode.COUNTDOWN;
            int defaultMins = selectedPassages.size() >= 3 ? 60 : selectedPassages.size() * 20;
            timeLimitSeconds = defaultMins * 60;
        } else {
            timerMode = req.getTimerMode() != null ? req.getTimerMode() : ReadingTimerMode.COUNTUP;
            if (timerMode == ReadingTimerMode.COUNTDOWN) {
                int mins = req.getCustomTimeMinutes() != null
                        ? req.getCustomTimeMinutes()
                        : (selectedPassages.size() >= 3 ? 60 : selectedPassages.size() * 20);
                timeLimitSeconds = mins * 60;
            } else {
                timeLimitSeconds = null;
            }
        }

        ReadingSession session = ReadingSession.builder()
                .user(user)
                .test(test)
                .mode(mode)
                .timerMode(timerMode)
                .selectedPassagesJson(writeJson(selectedPassages))
                .timeLimitSeconds(timeLimitSeconds)
                .elapsedSeconds(0)
                .status(ReadingSessionStatus.IN_PROGRESS)
                .userAnswersJson("{}")
                .reviewFlagsJson("[]")
                .highlightsJson("[]")
                .uiPreferencesJson(writeJson(ReadingUiPreferencesDto.builder().build()))
                .build();

        ReadingSession saved;
        try {
            saved = readingSessionRepository.saveAndFlush(session);
        } catch (DataIntegrityViolationException ex) {
            if (isActiveSessionUniqueViolation(ex)) {
                throw new ParroTalkException(ErrorCode.READING_ACTIVE_SESSION_EXISTS);
            }
            throw ex;
        }
        return toSessionResponse(saved);
    }

    private boolean isActiveSessionUniqueViolation(DataIntegrityViolationException ex) {
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 20; depth++) {
            String message = current.getMessage();
            if (message != null
                    && message.toLowerCase(Locale.ROOT).contains("uq_reading_sessions_user_test_in_progress")) {
                return true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return false;
    }

    /**
     * Lists paginated reading sessions belonging to the authenticated user.
     *
     * @param user authenticated user
     * @param page zero-based page index
     * @param size page size (clamped to 1..50)
     * @return paginated session summaries
     */
    @Transactional(readOnly = true)
    public PageResponse<ReadingSessionSummaryDto> listMySessions(User user, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)));
        Page<ReadingSession> result = readingSessionRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), pageable);
        List<ReadingSessionSummaryDto> content = result.getContent().stream()
                .map(this::toSessionSummary)
                .toList();
        return PageResponse.<ReadingSessionSummaryDto>builder()
                .content(content)
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    /**
     * Lists all in-progress reading sessions for the authenticated user, ordered most recently updated first.
     *
     * @param user authenticated user
     * @return list of active session summaries
     */
    @Transactional(readOnly = true)
    public List<ReadingSessionSummaryDto> listActiveSessions(User user) {
        return readingSessionRepository
                .findByUserIdAndStatusOrderByUpdatedAtDesc(user.getId(), ReadingSessionStatus.IN_PROGRESS)
                .stream()
                .map(this::toSessionSummary)
                .toList();
    }

    /**
     * Retrieves the active in-progress reading session summary for a specific test and user, if any.
     *
     * @param testId reading test ID
     * @param user   authenticated user
     * @return active session summary, or {@code null} if no in-progress session exists
     */
    @Transactional(readOnly = true)
    public ReadingSessionSummaryDto getActiveSessionForTest(UUID testId, User user) {
        return readingSessionRepository
                .findFirstByUserIdAndTestIdAndStatusOrderByUpdatedAtDesc(
                        user.getId(), testId, ReadingSessionStatus.IN_PROGRESS)
                .map(this::toSessionSummary)
                .orElse(null);
    }

    /**
     * Retrieves a reading session by ID after verifying caller ownership or admin role.
     *
     * @param sessionId reading session ID
     * @param user      authenticated caller
     * @return reading session response
     */
    @Transactional(readOnly = true)
    public ReadingSessionResponseDto getSession(UUID sessionId, User user) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);
        return toSessionResponse(session);
    }

    /**
     * Auto-saves in-progress answers, flags, highlights, UI preferences, and elapsed time.
     *
     * @param sessionId reading session ID
     * @param req       partial progress save payload
     * @param user      authenticated caller
     * @return updated reading session response
     */
    @Transactional
    public ReadingSessionResponseDto saveSessionProgress(
            UUID sessionId,
            ReadingSessionSaveRequestDto req,
            User user) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);

        if (session.getStatus() != ReadingSessionStatus.IN_PROGRESS) {
            throw new ParroTalkException(ErrorCode.READING_SESSION_ALREADY_SUBMITTED);
        }

        applySavePayload(session, req);
        ReadingSession saved = readingSessionRepository.save(session);
        return toSessionResponse(saved);
    }

    /**
     * Submits a reading session, grades answers against the answer key, and records learning activity.
     *
     * @param sessionId  reading session ID
     * @param finalState optional final state snapshot to apply before grading
     * @param user       authenticated caller
     * @return graded reading session response
     */
    @Transactional
    public ReadingSessionResponseDto submitSession(
            UUID sessionId,
            ReadingSessionSaveRequestDto finalState,
            User user) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user);

        if (session.getStatus() == ReadingSessionStatus.SUBMITTED) {
            return toSessionResponse(session);
        }

        if (finalState != null) {
            applySavePayload(session, finalState);
        }

        ReadingTest test = session.getTest();
        List<Integer> selectedPassages = readSelectedPassages(session);
        List<ReadingQuestionGroupDto> activeGroups = filterGroupsByPassages(readQuestionGroups(test), selectedPassages);
        List<ReadingAnswerSpecDto> fullAnswerKey = readAnswerKey(test);
        Map<String, String> userAnswers = readUserAnswers(session);

        ReadingGradingResultDto grading = answerGrader.grade(
                activeGroups, fullAnswerKey, userAnswers, test.getTestType());

        session.setStatus(ReadingSessionStatus.SUBMITTED);
        session.setCorrectCount(grading.getCorrectCount());
        session.setTotalQuestions(grading.getTotalQuestions());
        session.setAccuracyPercent(grading.getAccuracyPercent());
        session.setEstimatedBand(grading.getEstimatedBand());
        session.setGradingResultJson(writeJson(grading));
        session.setSubmittedAt(LocalDateTime.now());

        ReadingSession saved = readingSessionRepository.save(session);

        if (user != null) {
            learningActivityService.recordCompletedLesson(user.getId(), grading.getAccuracyPercent());
        }

        return toSessionResponse(saved);
    }

    /**
     * Applies non-null fields from a save request onto a {@link ReadingSession} entity.
     *
     * @param session target session entity
     * @param req     save request payload
     */
    private void applySavePayload(ReadingSession session, ReadingSessionSaveRequestDto req) {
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
        if (req.getUiPreferences() != null) {
            session.setUiPreferencesJson(writeJson(req.getUiPreferences()));
        }
        if (req.getElapsedSeconds() != null && req.getElapsedSeconds() >= 0) {
            session.setElapsedSeconds(req.getElapsedSeconds());
        }
    }

    /**
     * Persists a newly parsed {@link ReadingTest} in {@link ReadingTestStatus#PENDING_REVIEW} state.
     *
     * @param normalized     normalized test structure
     * @param sourceType     upload source type
     * @param sourceFileName original file name, if any
     * @param owner          test owner
     * @return saved {@link ReadingTest} entity
     */
    private ReadingTest persistParsedTest(
            ReadingParsedStructureValidator.NormalizedReadingTest normalized,
            ReadingSourceType sourceType,
            String sourceFileName,
            User owner) {

        ReadingTest entity = ReadingTest.builder()
                .owner(owner)
                .title(normalized.getTitle())
                .testType(normalized.getTestType())
                .visibility(ReadingTestVisibility.PRIVATE)
                .status(ReadingTestStatus.PENDING_REVIEW)
                .sourceType(sourceType)
                .sourceFileName(sourceFileName)
                .passageCount(normalized.getPassages().size())
                .totalQuestions(normalized.getTotalQuestions())
                .recommendedTimeMinutes(normalized.getRecommendedTimeMinutes())
                .answerSource(normalized.getAnswerSource())
                .passagesJson(writeJson(normalized.getPassages()))
                .questionGroupsJson(writeJson(normalized.getQuestionGroups()))
                .answerKeyJson(writeJson(normalized.getAnswerKey()))
                .questionTypeTags(normalized.getQuestionTypeTags())
                .build();

        return readingTestRepository.save(entity);
    }

    /**
     * Enforces the 24-hour reading test upload quota based on the user's role.
     *
     * @param user authenticated uploader
     */
    private void enforceDailyUploadQuota(User user) {
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        int limit = user.getRole() == Role.PRO_USER ? proUserDailyUploadLimit : userDailyUploadLimit;
        long usedToday = readingTestRepository.countUploadsByOwnerSince(
                user.getId(), LocalDateTime.now().minusHours(24));
        if (usedToday >= limit) {
            throw new RateLimitExceededException(ONE_DAY_SECONDS, ErrorCode.READING_UPLOAD_LIMIT_EXCEEDED);
        }
    }

    /**
     * Maps a {@link ReadingTest} entity to a spoiler-free {@link ReadingStructureVerificationDto}.
     *
     * @param test reading test entity
     * @return verification summary DTO
     */
    private ReadingStructureVerificationDto toVerificationDto(ReadingTest test) {
        List<ReadingPassageDto> passages = readPassages(test);
        List<ReadingQuestionGroupDto> groups = readQuestionGroups(test);
        List<ReadingAnswerSpecDto> answers = readAnswerKey(test);

        int answeredCount = (int) answers.stream()
                .filter(a -> StringUtils.isNotBlank(a.getCorrectAnswer()))
                .count();

        List<ReadingStructureVerificationDto.PassageSummary> passageSummaries = passages.stream()
                .map(p -> {
                    int wc = p.getParagraphs().stream()
                            .mapToInt(para -> ReadingAnswerGrader.countWords(para.getText()))
                            .sum();
                    return ReadingStructureVerificationDto.PassageSummary.builder()
                            .passageNumber(p.getPassageNumber())
                            .title(p.getTitle())
                            .paragraphCount(p.getParagraphs().size())
                            .wordCount(wc)
                            .hasDiagrams(p.getDiagrams() != null && !p.getDiagrams().isEmpty())
                            .build();
                })
                .toList();

        List<ReadingStructureVerificationDto.QuestionGroupSummary> groupSummaries = groups.stream()
                .map(g -> ReadingStructureVerificationDto.QuestionGroupSummary.builder()
                        .groupId(g.getGroupId())
                        .passageNumber(g.getPassageNumber())
                        .questionType(g.getQuestionType())
                        .startQuestion(g.getStartQuestion())
                        .endQuestion(g.getEndQuestion())
                        .questionCount(g.getQuestions().size())
                        .instructionPreview(StringUtils.abbreviate(g.getInstruction(), 140))
                        .build())
                .toList();

        return ReadingStructureVerificationDto.builder()
                .testId(test.getId())
                .title(test.getTitle())
                .testType(test.getTestType())
                .visibility(test.getVisibility())
                .status(test.getStatus())
                .sourceType(test.getSourceType())
                .sourceFileName(test.getSourceFileName())
                .passageCount(test.getPassageCount())
                .totalQuestions(test.getTotalQuestions())
                .recommendedTimeMinutes(test.getRecommendedTimeMinutes())
                .answerSource(test.getAnswerSource())
                .answeredCount(answeredCount)
                .questionTypeTags(readingTestMapper.parseTagsList(test.getQuestionTypeTags()))
                .passageSummaries(passageSummaries)
                .questionGroupSummaries(groupSummaries)
                .build();
    }

    /**
     * Maps a {@link Page} of {@link ReadingTest} entities to a {@link PageResponse} of summary DTOs.
     *
     * @param page entity page
     * @return paginated summary DTO response
     */
    private PageResponse<ReadingTestSummaryDto> toTestSummaryPage(Page<ReadingTest> page) {
        List<ReadingTestSummaryDto> items = page.getContent().stream()
                .map(readingTestMapper::toSummaryDto)
                .toList();

        return PageResponse.<ReadingTestSummaryDto>builder()
                .content(items)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    /**
     * Maps a {@link ReadingSession} entity to a {@link ReadingSessionResponseDto},
     * hiding answer keys and grading results until the session is submitted.
     *
     * @param session reading session entity
     * @return session response DTO
     */
    private ReadingSessionResponseDto toSessionResponse(ReadingSession session) {
        ReadingTest test = session.getTest();
        List<Integer> selectedPassages = readSelectedPassages(session);
        List<ReadingPassageDto> activePassages = filterPassagesByNumbers(readPassages(test), selectedPassages);
        List<ReadingQuestionGroupDto> activeGroups = filterGroupsByPassages(readQuestionGroups(test), selectedPassages);

        boolean isSubmitted = session.getStatus() == ReadingSessionStatus.SUBMITTED;
        ReadingGradingResultDto grading = isSubmitted ? readGradingResult(session) : null;
        List<ReadingAnswerSpecDto> answerKey = isSubmitted
                ? filterAnswersByGroups(readAnswerKey(test), activeGroups)
                : null;

        if (isSubmitted && grading != null && grading.getQuestionResults() != null && answerKey != null) {
            Map<Integer, ReadingAnswerSpecDto> answerByNum = new HashMap<>();
            for (ReadingAnswerSpecDto spec : answerKey) {
                answerByNum.put(spec.getQuestionNumber(), spec);
            }
            for (ReadingQuestionResultDto res : grading.getQuestionResults()) {
                ReadingAnswerSpecDto spec = answerByNum.get(res.getQuestionNumber());
                if (spec == null) continue;
                if (StringUtils.isBlank(res.getExplanationVn()) && StringUtils.isNotBlank(spec.getExplanationVn())) {
                    res.setExplanationVn(spec.getExplanationVn());
                }
                if (StringUtils.isBlank(res.getEvidenceQuote()) && StringUtils.isNotBlank(spec.getEvidenceQuote())) {
                    res.setEvidenceQuote(spec.getEvidenceQuote());
                }
                if (StringUtils.isBlank(res.getEvidenceParagraphId())
                        && StringUtils.isNotBlank(spec.getEvidenceParagraphId())) {
                    res.setEvidenceParagraphId(spec.getEvidenceParagraphId());
                }
            }
        }

        return ReadingSessionResponseDto.builder()
                .sessionId(session.getId())
                .testId(test.getId())
                .testTitle(test.getTitle())
                .testType(test.getTestType())
                .answerSource(test.getAnswerSource())
                .mode(session.getMode())
                .timerMode(session.getTimerMode())
                .selectedPassages(selectedPassages)
                .timeLimitSeconds(session.getTimeLimitSeconds())
                .elapsedSeconds(session.getElapsedSeconds())
                .status(session.getStatus())
                .passages(activePassages)
                .questionGroups(activeGroups)
                .userAnswers(readUserAnswers(session))
                .reviewFlags(readReviewFlags(session))
                .highlights(readHighlights(session))
                .uiPreferences(readUiPreferences(session))
                .correctCount(session.getCorrectCount())
                .totalQuestions(session.getTotalQuestions())
                .accuracyPercent(session.getAccuracyPercent())
                .estimatedBand(session.getEstimatedBand())
                .gradingResult(grading)
                .answerKey(answerKey)
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .submittedAt(session.getSubmittedAt())
                .build();
    }

    /**
     * Maps a {@link ReadingSession} entity to a lightweight {@link ReadingSessionSummaryDto}.
     *
     * @param session reading session entity
     * @return session summary DTO
     */
    private ReadingSessionSummaryDto toSessionSummary(ReadingSession session) {
        List<Integer> selectedPassages = readSelectedPassages(session);
        Map<String, String> userAnswers = readUserAnswers(session);
        int answeredCount = (int) userAnswers.values().stream()
                .filter(StringUtils::isNotBlank)
                .count();

        Integer totalQuestions = session.getTotalQuestions();
        if (totalQuestions == null && session.getTest() != null) {
            List<ReadingQuestionGroupDto> activeGroups = filterGroupsByPassages(
                    readQuestionGroups(session.getTest()), selectedPassages);
            int selectedQuestionCount = activeGroups.stream()
                    .mapToInt(g -> g.getQuestions() != null ? g.getQuestions().size() : 0)
                    .sum();
            totalQuestions = selectedQuestionCount > 0
                    ? selectedQuestionCount
                    : session.getTest().getTotalQuestions();
        }

        return ReadingSessionSummaryDto.builder()
                .sessionId(session.getId())
                .testId(session.getTest().getId())
                .testTitle(session.getTest().getTitle())
                .testType(session.getTest().getTestType())
                .mode(session.getMode())
                .timerMode(session.getTimerMode())
                .selectedPassages(selectedPassages)
                .elapsedSeconds(session.getElapsedSeconds())
                .timeLimitSeconds(session.getTimeLimitSeconds())
                .status(session.getStatus())
                .answeredCount(answeredCount)
                .correctCount(session.getCorrectCount())
                .totalQuestions(totalQuestions)
                .accuracyPercent(session.getAccuracyPercent())
                .estimatedBand(session.getEstimatedBand())
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .submittedAt(session.getSubmittedAt())
                .build();
    }

    /**
     * Finds a reading test by ID or throws {@link ErrorCode#READING_TEST_NOT_FOUND}.
     *
     * @param testId reading test ID
     * @return reading test entity
     */
    private ReadingTest findTestOrThrow(UUID testId) {
        return readingTestRepository.findById(testId)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_TEST_NOT_FOUND));
    }

    /**
     * Finds a reading session by ID with its test and owner loaded, or throws {@link ErrorCode#READING_SESSION_NOT_FOUND}.
     *
     * @param sessionId reading session ID
     * @return reading session entity
     */
    private ReadingSession findSessionOrThrow(UUID sessionId) {
        return readingSessionRepository.findWithTestById(sessionId)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_SESSION_NOT_FOUND));
    }

    /**
     * Checks whether the given user has {@link Role#ADMIN}.
     *
     * @param user user or {@code null}
     * @return {@code true} if the user is an administrator
     */
    private boolean isAdmin(User user) {
        return user != null && user.getRole() == Role.ADMIN;
    }

    /**
     * Checks whether the caller owns the test or is an administrator.
     *
     * @param test reading test entity
     * @param user caller or {@code null}
     * @return {@code true} if the caller is the owner or an admin
     */
    private boolean isOwnerOrAdmin(ReadingTest test, User user) {
        if (user == null) return false;
        if (isAdmin(user)) return true;
        return test.getOwner() != null && Objects.equals(test.getOwner().getId(), user.getId());
    }

    /**
     * Verifies that the caller can read the given test (public & ready, or owner/admin).
     *
     * @param test reading test entity
     * @param user caller or {@code null}
     */
    private void ensureCanReadTest(ReadingTest test, User user) {
        if (test.getVisibility() == ReadingTestVisibility.PUBLIC && test.getStatus() == ReadingTestStatus.READY) {
            return;
        }
        if (!isOwnerOrAdmin(test, user)) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    /**
     * Verifies that the caller can modify the given test (owner or admin).
     *
     * @param test reading test entity
     * @param user caller
     */
    private void ensureCanModifyTest(ReadingTest test, User user) {
        if (!isOwnerOrAdmin(test, user)) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    /**
     * Verifies that the caller can access the given session via user ownership or admin role.
     *
     * @param session reading session entity
     * @param user    authenticated caller
     */
    private void ensureCanAccessSession(ReadingSession session, User user) {
        if (isAdmin(user)) {
            return;
        }
        if (user == null || session.getUser() == null
                || !Objects.equals(session.getUser().getId(), user.getId())) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    /**
     * Filters passages to only those whose passage number is in {@code selected}.
     *
     * @param all      all passages in the test
     * @param selected selected passage numbers
     * @return filtered list of passages
     */
    private List<ReadingPassageDto> filterPassagesByNumbers(List<ReadingPassageDto> all, List<Integer> selected) {
        Set<Integer> allowed = new LinkedHashSet<>(selected);
        return all.stream().filter(p -> allowed.contains(p.getPassageNumber())).toList();
    }

    /**
     * Filters question groups to only those belonging to {@code selected} passage numbers.
     *
     * @param all      all question groups in the test
     * @param selected selected passage numbers
     * @return filtered list of question groups
     */
    private List<ReadingQuestionGroupDto> filterGroupsByPassages(List<ReadingQuestionGroupDto> all, List<Integer> selected) {
        Set<Integer> allowed = new LinkedHashSet<>(selected);
        return all.stream().filter(g -> allowed.contains(g.getPassageNumber())).toList();
    }

    /**
     * Filters answer key entries to only questions present in {@code activeGroups}.
     *
     * @param allAnswers   full answer key list
     * @param activeGroups active question groups
     * @return filtered answer specifications
     */
    private List<ReadingAnswerSpecDto> filterAnswersByGroups(
            List<ReadingAnswerSpecDto> allAnswers,
            List<ReadingQuestionGroupDto> activeGroups) {
        Set<Integer> activeNums = new LinkedHashSet<>();
        for (ReadingQuestionGroupDto g : activeGroups) {
            for (ReadingQuestionItemDto q : g.getQuestions()) {
                activeNums.add(q.getQuestionNumber());
            }
        }
        return allAnswers.stream().filter(a -> activeNums.contains(a.getQuestionNumber())).toList();
    }

    /**
     * Deserializes the passages JSON column of a {@link ReadingTest}.
     *
     * @param test reading test entity
     * @return list of passages
     */
    private List<ReadingPassageDto> readPassages(ReadingTest test) {
        return readJsonList(test.getPassagesJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the question groups JSON column of a {@link ReadingTest}.
     *
     * @param test reading test entity
     * @return list of question groups
     */
    private List<ReadingQuestionGroupDto> readQuestionGroups(ReadingTest test) {
        return readJsonList(test.getQuestionGroupsJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the answer key JSON column of a {@link ReadingTest}.
     *
     * @param test reading test entity
     * @return list of answer specifications
     */
    private List<ReadingAnswerSpecDto> readAnswerKey(ReadingTest test) {
        return readJsonList(test.getAnswerKeyJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the selected passage numbers JSON column of a {@link ReadingSession}.
     *
     * @param session reading session entity
     * @return list of selected passage numbers
     */
    private List<Integer> readSelectedPassages(ReadingSession session) {
        return readJsonList(session.getSelectedPassagesJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the user answers JSON map of a {@link ReadingSession}.
     *
     * @param session reading session entity
     * @return map of question number string to user answer
     */
    private Map<String, String> readUserAnswers(ReadingSession session) {
        if (StringUtils.isBlank(session.getUserAnswersJson())) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(session.getUserAnswersJson(), new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return new LinkedHashMap<>();
        }
    }

    /**
     * Deserializes the review flags JSON list of a {@link ReadingSession}.
     *
     * @param session reading session entity
     * @return list of flagged question numbers
     */
    private List<Integer> readReviewFlags(ReadingSession session) {
        return readJsonList(session.getReviewFlagsJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the highlights/annotations JSON list of a {@link ReadingSession}.
     *
     * @param session reading session entity
     * @return list of annotations
     */
    private List<ReadingAnnotationDto> readHighlights(ReadingSession session) {
        return readJsonList(session.getHighlightsJson(), new TypeReference<>() {});
    }

    /**
     * Deserializes the UI preferences JSON object of a {@link ReadingSession}, falling back to defaults.
     *
     * @param session reading session entity
     * @return UI preferences DTO
     */
    private ReadingUiPreferencesDto readUiPreferences(ReadingSession session) {
        if (StringUtils.isBlank(session.getUiPreferencesJson())) {
            return ReadingUiPreferencesDto.builder().build();
        }
        try {
            return objectMapper.readValue(session.getUiPreferencesJson(), ReadingUiPreferencesDto.class);
        } catch (JsonProcessingException e) {
            return ReadingUiPreferencesDto.builder().build();
        }
    }

    /**
     * Deserializes the grading result JSON object of a submitted {@link ReadingSession}.
     *
     * @param session reading session entity
     * @return grading result DTO, or {@code null} if absent or invalid
     */
    private ReadingGradingResultDto readGradingResult(ReadingSession session) {
        if (StringUtils.isBlank(session.getGradingResultJson())) {
            return null;
        }
        try {
            return objectMapper.readValue(session.getGradingResultJson(), ReadingGradingResultDto.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /**
     * Safely deserializes a JSON array string into a typed {@link List}, returning an empty list on failure.
     *
     * @param json    JSON array string
     * @param typeRef Jackson type reference for the target list type
     * @param <T>     element type
     * @return deserialized list
     */
    private <T> List<T> readJsonList(String json, TypeReference<List<T>> typeRef) {
        if (StringUtils.isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            List<T> result = objectMapper.readValue(json, typeRef);
            return result != null ? result : new ArrayList<>();
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize JSON list: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /**
     * Serializes an object to JSON for persistence in a text column.
     *
     * @param obj object to serialize
     * @return JSON string
     */
    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize reading JSON payload", e);
        }
    }

}
