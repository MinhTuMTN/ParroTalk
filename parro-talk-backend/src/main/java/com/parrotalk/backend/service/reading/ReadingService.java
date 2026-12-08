package com.parrotalk.backend.service.reading;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.reading.ReadingAnnotationDto;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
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
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingTestUpdateRequestDto;
import com.parrotalk.backend.dto.reading.ReadingUiPreferencesDto;
import com.parrotalk.backend.entity.ReadingSession;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.repository.ReadingSessionRepository;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.service.UserLearningActivityService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReadingService {

    private static final int USER_DAILY_UPLOAD_LIMIT = 5;
    private static final int PRO_USER_DAILY_UPLOAD_LIMIT = 30;
    private static final long ONE_DAY_SECONDS = 86_400L;

    private final ReadingTestRepository readingTestRepository;
    private final ReadingSessionRepository readingSessionRepository;
    private final ReadingDocumentExtractor documentExtractor;
    private final ReadingParserAiService parserAiService;
    private final ReadingParsedStructureValidator structureValidator;
    private final ReadingAnswerGrader answerGrader;
    private final UserLearningActivityService learningActivityService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    @Transactional(readOnly = true)
    public PageResponse<ReadingTestSummaryDto> listPublicTests(
            ReadingTestType testType,
            Integer passageCount,
            String questionType,
            String search,
            int page,
            int size,
            User currentUser) {

        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "systemSeed", "createdAt"));

        Specification<ReadingTest> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("visibility"), ReadingTestVisibility.PUBLIC));
            predicates.add(cb.equal(root.get("status"), ReadingTestStatus.READY));

            if (testType != null) {
                predicates.add(cb.equal(root.get("testType"), testType));
            }
            if (passageCount != null && passageCount > 0) {
                if (passageCount >= 3) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("passageCount"), 3));
                } else {
                    predicates.add(cb.equal(root.get("passageCount"), passageCount));
                }
            }
            if (StringUtils.isNotBlank(questionType)) {
                predicates.add(cb.like(cb.upper(root.get("questionTypeTags")),
                        "%" + questionType.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            if (StringUtils.isNotBlank(search)) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<ReadingTest> resultPage = readingTestRepository.findAll(spec, pageable);
        return toTestSummaryPage(resultPage, currentUser);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReadingTestSummaryDto> listMyTests(User user, int page, int size) {
        requireAuthenticated(user);
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)));
        Page<ReadingTest> resultPage = readingTestRepository.findByOwnerIdOrderByCreatedAtDesc(user.getId(), pageable);
        return toTestSummaryPage(resultPage, user);
    }

    public ReadingStructureVerificationDto uploadFile(
            MultipartFile file,
            String title,
            ReadingTestType testType,
            String rawAnswerKey,
            User user) {
        requireAuthenticated(user);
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

    public ReadingStructureVerificationDto uploadPastedText(ReadingPasteUploadRequestDto request, User user) {
        requireAuthenticated(user);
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

    @Transactional(readOnly = true)
    public ReadingStructureVerificationDto getVerificationSummary(UUID testId, User user) {
        requireAuthenticated(user);
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        return toVerificationDto(test);
    }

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
                .description(test.getDescription())
                .testType(test.getTestType())
                .visibility(test.getVisibility())
                .status(test.getStatus())
                .sourceType(test.getSourceType())
                .sourceFileName(test.getSourceFileName())
                .passageCount(test.getPassageCount())
                .totalQuestions(test.getTotalQuestions())
                .recommendedTimeMinutes(test.getRecommendedTimeMinutes())
                .answerSource(test.getAnswerSource())
                .systemSeed(test.isSystemSeed())
                .owner(isOwnerOrAdmin(test, user))
                .passages(passages)
                .questionGroups(groups)
                .answerKey(answers)
                .createdAt(test.getCreatedAt())
                .build();
    }

    @Transactional
    public ReadingStructureVerificationDto updateTest(UUID testId, ReadingTestUpdateRequestDto req, User user) {
        requireAuthenticated(user);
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
        if (req.getDescription() != null) {
            test.setDescription(StringUtils.trimToNull(req.getDescription()));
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

    @Transactional
    public ReadingStructureVerificationDto confirmTest(UUID testId, User user) {
        requireAuthenticated(user);
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        test.setStatus(ReadingTestStatus.READY);
        return toVerificationDto(readingTestRepository.save(test));
    }

    @Transactional
    public void deleteTest(UUID testId, User user) {
        requireAuthenticated(user);
        ReadingTest test = findTestOrThrow(testId);
        ensureCanModifyTest(test, user);
        readingSessionRepository.softDeleteByTestId(testId);
        readingTestRepository.softDeleteById(testId);
    }

    public ReadingStructureVerificationDto parseAndAttachAnswers(
            UUID testId,
            ReadingParseAnswersRequestDto req,
            User user) {
        requireAuthenticated(user);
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

    private record PassagesAndGroups(List<ReadingPassageDto> passages, List<ReadingQuestionGroupDto> groups) {
    }

    public ReadingStructureVerificationDto generateAnswersWithAi(UUID testId, User user) {
        requireAuthenticated(user);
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

    private record ExplainLookupResult(
            ReadingAnswerSpecDto cached,
            ReadingPassageDto targetPassage,
            ReadingQuestionGroupDto targetGroup,
            ReadingQuestionItemDto targetItem,
            ReadingAnswerSpecDto existing) {
    }

    public ReadingAnswerSpecDto explainQuestion(UUID testId, int questionNumber, User user) {
        requireAuthenticated(user);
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

    public ReadingContextualLookupResponseDto contextualLookup(ReadingContextualLookupRequestDto req, User user) {
        requireAuthenticated(user);
        return parserAiService.lookupContextualMeaning(req, user);
    }

    @Transactional
    public ReadingSessionResponseDto startSession(ReadingStartSessionRequestDto req, User user) {
        ReadingTest test = findTestOrThrow(req.getTestId());
        ensureCanReadTest(test, user);

        if (test.getStatus() == ReadingTestStatus.PENDING_REVIEW && isOwnerOrAdmin(test, user)) {
            test.setStatus(ReadingTestStatus.READY);
            readingTestRepository.save(test);
        }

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

        String guestToken = user == null ? UUID.randomUUID().toString() : null;

        ReadingSession session = ReadingSession.builder()
                .user(user)
                .guestToken(guestToken)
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

        ReadingSession saved = readingSessionRepository.save(session);
        return toSessionResponse(saved, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReadingSessionSummaryDto> listMySessions(User user, int page, int size) {
        requireAuthenticated(user);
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

    @Transactional(readOnly = true)
    public List<ReadingSessionSummaryDto> listActiveSessions(User user) {
        requireAuthenticated(user);
        return readingSessionRepository
                .findTop5ByUserIdAndStatusOrderByUpdatedAtDesc(user.getId(), ReadingSessionStatus.IN_PROGRESS)
                .stream()
                .map(this::toSessionSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReadingSessionResponseDto getSession(UUID sessionId, User user, String guestToken) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user, guestToken);
        return toSessionResponse(session, false);
    }

    @Transactional
    public ReadingSessionResponseDto saveSessionProgress(
            UUID sessionId,
            ReadingSessionSaveRequestDto req,
            User user,
            String guestToken) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user, guestToken);

        if (session.getStatus() != ReadingSessionStatus.IN_PROGRESS) {
            throw new ParroTalkException(ErrorCode.READING_SESSION_ALREADY_SUBMITTED);
        }

        applySavePayload(session, req);
        ReadingSession saved = readingSessionRepository.save(session);
        return toSessionResponse(saved, false);
    }

    @Transactional
    public ReadingSessionResponseDto submitSession(
            UUID sessionId,
            ReadingSessionSaveRequestDto finalState,
            User user,
            String guestToken) {
        ReadingSession session = findSessionOrThrow(sessionId);
        ensureCanAccessSession(session, user, guestToken);

        if (session.getStatus() == ReadingSessionStatus.SUBMITTED) {
            return toSessionResponse(session, false);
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

        return toSessionResponse(saved, false);
    }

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

    private ReadingTest persistParsedTest(
            ReadingParsedStructureValidator.NormalizedReadingTest normalized,
            ReadingSourceType sourceType,
            String sourceFileName,
            User owner) {

        ReadingTest entity = ReadingTest.builder()
                .owner(owner)
                .title(normalized.getTitle())
                .description(normalized.getDescription())
                .testType(normalized.getTestType())
                .visibility(ReadingTestVisibility.PRIVATE)
                .status(ReadingTestStatus.PENDING_REVIEW)
                .sourceType(sourceType)
                .sourceFileName(sourceFileName)
                .passageCount(normalized.getPassages().size())
                .totalQuestions(normalized.getTotalQuestions())
                .recommendedTimeMinutes(normalized.getRecommendedTimeMinutes())
                .answerSource(normalized.getAnswerSource())
                .systemSeed(false)
                .passagesJson(writeJson(normalized.getPassages()))
                .questionGroupsJson(writeJson(normalized.getQuestionGroups()))
                .answerKeyJson(writeJson(normalized.getAnswerKey()))
                .questionTypeTags(normalized.getQuestionTypeTags())
                .build();

        return readingTestRepository.save(entity);
    }

    private void enforceDailyUploadQuota(User user) {
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        int limit = user.getRole() == Role.PRO_USER ? PRO_USER_DAILY_UPLOAD_LIMIT : USER_DAILY_UPLOAD_LIMIT;
        long usedToday = readingTestRepository.countUploadsByOwnerSince(
                user.getId(), LocalDateTime.now().minusHours(24));
        if (usedToday >= limit) {
            throw new RateLimitExceededException(
                    ONE_DAY_SECONDS,
                    "Bạn đã đạt giới hạn " + limit + " đề Reading tải lên trong 24 giờ. Vui lòng thử lại sau hoặc nâng cấp Pro.");
        }
    }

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
                .description(test.getDescription())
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
                .questionTypeTags(parseTagsList(test.getQuestionTypeTags()))
                .passageSummaries(passageSummaries)
                .questionGroupSummaries(groupSummaries)
                .build();
    }

    private PageResponse<ReadingTestSummaryDto> toTestSummaryPage(Page<ReadingTest> page, User currentUser) {
        List<ReadingTestSummaryDto> items = page.getContent().stream()
                .map(t -> ReadingTestSummaryDto.builder()
                        .id(t.getId())
                        .title(t.getTitle())
                        .description(t.getDescription())
                        .testType(t.getTestType())
                        .visibility(t.getVisibility())
                        .status(t.getStatus())
                        .sourceType(t.getSourceType())
                        .sourceFileName(t.getSourceFileName())
                        .passageCount(t.getPassageCount())
                        .totalQuestions(t.getTotalQuestions())
                        .recommendedTimeMinutes(t.getRecommendedTimeMinutes())
                        .answerSource(t.getAnswerSource())
                        .systemSeed(t.isSystemSeed())
                        .owner(isOwnerOrAdmin(t, currentUser))
                        .questionTypeTags(parseTagsList(t.getQuestionTypeTags()))
                        .createdAt(t.getCreatedAt())
                        .build())
                .toList();

        return PageResponse.<ReadingTestSummaryDto>builder()
                .content(items)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    private ReadingSessionResponseDto toSessionResponse(ReadingSession session, boolean includeGuestToken) {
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
                .guestToken(includeGuestToken ? session.getGuestToken() : null)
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

    private ReadingSessionSummaryDto toSessionSummary(ReadingSession session) {
        return ReadingSessionSummaryDto.builder()
                .sessionId(session.getId())
                .testId(session.getTest().getId())
                .testTitle(session.getTest().getTitle())
                .testType(session.getTest().getTestType())
                .mode(session.getMode())
                .timerMode(session.getTimerMode())
                .selectedPassages(readSelectedPassages(session))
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

    private ReadingTest findTestOrThrow(UUID testId) {
        return readingTestRepository.findById(testId)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_TEST_NOT_FOUND));
    }

    private ReadingSession findSessionOrThrow(UUID sessionId) {
        return readingSessionRepository.findWithTestById(sessionId)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_SESSION_NOT_FOUND));
    }

    private void requireAuthenticated(User user) {
        if (user == null) {
            throw new ParroTalkException(ErrorCode.UNAUTHORIZED);
        }
    }

    private boolean isAdmin(User user) {
        return user != null && user.getRole() == Role.ADMIN;
    }

    private boolean isOwnerOrAdmin(ReadingTest test, User user) {
        if (user == null) return false;
        if (isAdmin(user)) return true;
        return test.getOwner() != null && Objects.equals(test.getOwner().getId(), user.getId());
    }

    private void ensureCanReadTest(ReadingTest test, User user) {
        if (test.getVisibility() == ReadingTestVisibility.PUBLIC && test.getStatus() == ReadingTestStatus.READY) {
            return;
        }
        if (!isOwnerOrAdmin(test, user)) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    private void ensureCanModifyTest(ReadingTest test, User user) {
        if (!isOwnerOrAdmin(test, user)) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    private void ensureCanAccessSession(ReadingSession session, User user, String guestToken) {
        if (isAdmin(user)) {
            return;
        }
        if (session.getUser() != null) {
            if (user == null || !Objects.equals(session.getUser().getId(), user.getId())) {
                throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
            }
            return;
        }
        // Guest session: must match guestToken (unless test is public and caller holds token)
        if (StringUtils.isBlank(session.getGuestToken())
                || !Objects.equals(session.getGuestToken(), StringUtils.trimToEmpty(guestToken))) {
            throw new ParroTalkException(ErrorCode.READING_FORBIDDEN);
        }
    }

    private List<ReadingPassageDto> filterPassagesByNumbers(List<ReadingPassageDto> all, List<Integer> selected) {
        Set<Integer> allowed = new LinkedHashSet<>(selected);
        return all.stream().filter(p -> allowed.contains(p.getPassageNumber())).toList();
    }

    private List<ReadingQuestionGroupDto> filterGroupsByPassages(List<ReadingQuestionGroupDto> all, List<Integer> selected) {
        Set<Integer> allowed = new LinkedHashSet<>(selected);
        return all.stream().filter(g -> allowed.contains(g.getPassageNumber())).toList();
    }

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

    private List<ReadingPassageDto> readPassages(ReadingTest test) {
        return readJsonList(test.getPassagesJson(), new TypeReference<>() {});
    }

    private List<ReadingQuestionGroupDto> readQuestionGroups(ReadingTest test) {
        return readJsonList(test.getQuestionGroupsJson(), new TypeReference<>() {});
    }

    private List<ReadingAnswerSpecDto> readAnswerKey(ReadingTest test) {
        return readJsonList(test.getAnswerKeyJson(), new TypeReference<>() {});
    }

    private List<Integer> readSelectedPassages(ReadingSession session) {
        return readJsonList(session.getSelectedPassagesJson(), new TypeReference<>() {});
    }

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

    private List<Integer> readReviewFlags(ReadingSession session) {
        return readJsonList(session.getReviewFlagsJson(), new TypeReference<>() {});
    }

    private List<ReadingAnnotationDto> readHighlights(ReadingSession session) {
        return readJsonList(session.getHighlightsJson(), new TypeReference<>() {});
    }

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

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize reading JSON payload", e);
        }
    }

    private static List<String> parseTagsList(String tags) {
        if (StringUtils.isBlank(tags)) {
            return List.of();
        }
        return Arrays.stream(tags.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();
    }
}
