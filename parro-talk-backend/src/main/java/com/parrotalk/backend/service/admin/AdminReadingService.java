package com.parrotalk.backend.service.admin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionResponseDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingPasteUploadRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingSessionDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingStatsDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestListRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestSummaryDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestUpdateRequestDto;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingStructureVerificationDto;
import com.parrotalk.backend.dto.reading.ReadingTestDetailDto;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.AdminReadingRepository;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.service.reading.ReadingAnswerGrader;
import com.parrotalk.backend.service.reading.ReadingDocumentExtractor;
import com.parrotalk.backend.service.reading.ReadingParsedStructureValidator;
import com.parrotalk.backend.service.reading.ReadingParserAiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Administrative service for managing IELTS Reading tests, KPI metrics,
 * admin uploads (quota-exempt), bulk operations, and user reading sessions.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AdminReadingService {

    /** Allowed CEFR proficiency level values */
    private static final Set<String> ALLOWED_CEFR_LEVELS = Set.of("A1", "A2", "B1", "B2", "C1", "C2");

    /** Repository for reading test entities */
    private final ReadingTestRepository readingTestRepository;

    /** Custom admin repository for reading statistics, listings, bulk actions, and sessions */
    private final AdminReadingRepository adminReadingRepository;

    /** Extractor for PDF, DOCX, and plain-text reading documents */
    private final ReadingDocumentExtractor documentExtractor;

    /** AI service for parsing reading test structures and answer keys */
    private final ReadingParserAiService parserAiService;

    /** Validator/normalizer for parsed reading test structures */
    private final ReadingParsedStructureValidator structureValidator;

    /** JSON serializer/deserializer for embedded JSON columns */
    private final ObjectMapper objectMapper;

    /** Transaction template for short database transactions around AI calls */
    private final TransactionTemplate transactionTemplate;

    /**
     * Retrieves aggregate reading test and session KPI metrics for the admin dashboard.
     *
     * @return admin reading KPI metrics
     */
    @Transactional(readOnly = true)
    public AdminReadingStatsDto getStats() {
        return adminReadingRepository.getStats();
    }

    /**
     * Lists paginated reading test summaries with admin filters, sorting, owner info, and session counts.
     *
     * @param request filter, sorting, and pagination parameters
     * @return paginated admin reading test summaries
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminReadingTestSummaryDto> listTests(AdminReadingTestListRequestDto request) {
        Page<AdminReadingTestSummaryDto> page = adminReadingRepository.findAdminTestSummaries(request);
        return PageResponse.<AdminReadingTestSummaryDto>builder()
                .content(page.getContent())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    /**
     * Lists distinct non-blank categories across all non-deleted reading tests, sorted alphabetically.
     *
     * @return sorted list of category names
     */
    @Transactional(readOnly = true)
    public List<String> listCategories() {
        return adminReadingRepository.findDistinctCategories();
    }

    /**
     * Uploads a PDF, DOCX, or TXT file as an administrator (bypassing user daily upload quotas),
     * parses it via AI, and persists it as {@link ReadingSourceType#ADMIN_CREATED} and {@link ReadingTestStatus#READY}.
     *
     * @param file         uploaded reading document
     * @param title        optional custom title
     * @param testType     optional IELTS module type
     * @param category     optional category/collection
     * @param cefrLevel    optional CEFR level
     * @param visibility   optional visibility (defaults to {@link ReadingTestVisibility#PUBLIC})
     * @param rawAnswerKey optional raw answer key text
     * @param admin        authenticated admin user
     * @return structure verification summary
     */
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto uploadFile(
            MultipartFile file,
            String title,
            ReadingTestType testType,
            String category,
            String cefrLevel,
            ReadingTestVisibility visibility,
            String rawAnswerKey,
            User admin) {
        String normalizedCefrLevel = normalizeCefrLevel(cefrLevel);
        ReadingDocumentExtractor.ExtractedDocument extracted = documentExtractor.extract(file);
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = parserAiService.parseDocument(
                extracted, title, testType, rawAnswerKey, admin);

        ReadingTestVisibility resolvedVisibility = visibility != null ? visibility : ReadingTestVisibility.PUBLIC;

        return transactionTemplate.execute(status -> {
            ReadingTest saved = persistAdminTest(
                    normalized,
                    extracted.getOriginalFilename(),
                    category,
                    normalizedCefrLevel,
                    resolvedVisibility,
                    admin);
            return toVerificationDto(saved);
        });
    }

    /**
     * Parses pasted raw text as an administrator (bypassing user daily upload quotas)
     * and persists it as {@link ReadingSourceType#ADMIN_CREATED} and {@link ReadingTestStatus#READY}.
     *
     * @param request pasted text upload request
     * @param admin   authenticated admin user
     * @return structure verification summary
     */
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto uploadPastedText(
            AdminReadingPasteUploadRequestDto request,
            User admin) {
        String normalizedCefrLevel = normalizeCefrLevel(request.getCefrLevel());
        ReadingDocumentExtractor.ExtractedDocument extracted = documentExtractor.extractPlainText(
                request.getRawText(), ReadingSourceType.TEXT_PASTE, "pasted-reading.txt");
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = parserAiService.parseDocument(
                extracted, request.getTitle(), request.getTestType(), request.getRawAnswerKey(), admin);

        ReadingTestVisibility resolvedVisibility = request.getVisibility() != null
                ? request.getVisibility()
                : ReadingTestVisibility.PUBLIC;

        return transactionTemplate.execute(status -> {
            ReadingTest saved = persistAdminTest(
                    normalized,
                    null,
                    request.getCategory(),
                    normalizedCefrLevel,
                    resolvedVisibility,
                    admin);
            return toVerificationDto(saved);
        });
    }

    /**
     * Retrieves full reading test details for administrative inspection and editing,
     * always including the answer key.
     *
     * @param testId reading test ID
     * @return full reading test detail DTO
     */
    @Transactional(readOnly = true)
    public ReadingTestDetailDto getTestDetail(UUID testId) {
        ReadingTest test = findTestOrThrow(testId);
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
                .owner(true)
                .passages(readPassages(test))
                .questionGroups(readQuestionGroups(test))
                .answerKey(readAnswerKey(test))
                .category(test.getCategory())
                .cefrLevel(test.getCefrLevel())
                .createdAt(test.getCreatedAt())
                .build();
    }

    /**
     * Performs a full administrative update of a reading test's metadata, visibility, status,
     * passages, question groups, and optional answer key.
     *
     * @param testId reading test ID
     * @param req    update request payload
     * @return updated structure verification summary
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public ReadingStructureVerificationDto updateTest(UUID testId, AdminReadingTestUpdateRequestDto req) {
        ReadingTest test = findTestOrThrow(testId);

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
        test.setTestType(normalized.getTestType());
        if (req.getCategory() != null) {
            test.setCategory(StringUtils.trimToNull(req.getCategory()));
        }
        if (req.getCefrLevel() != null) {
            test.setCefrLevel(normalizeCefrLevel(req.getCefrLevel()));
        }
        if (req.getVisibility() != null) {
            test.setVisibility(req.getVisibility());
        }
        if (req.getStatus() != null) {
            test.setStatus(req.getStatus());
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

        ReadingTest saved = readingTestRepository.save(test);
        return toVerificationDto(saved);
    }

    /**
     * Updates a reading test's visibility and returns the refreshed admin test summary.
     *
     * @param testId     reading test ID
     * @param visibility target visibility
     * @return refreshed admin reading test summary DTO
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public AdminReadingTestSummaryDto updateVisibility(UUID testId, ReadingTestVisibility visibility) {
        ReadingTest test = findTestOrThrow(testId);
        test.setVisibility(visibility);
        ReadingTest saved = readingTestRepository.saveAndFlush(test);
        return adminReadingRepository.findAdminTestSummaryById(testId)
                .orElseGet(() -> toFallbackSummaryDto(saved));
    }

    /**
     * Updates a reading test's readiness status and returns the refreshed admin test summary.
     *
     * @param testId reading test ID
     * @param status target status
     * @return refreshed admin reading test summary DTO
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public AdminReadingTestSummaryDto updateStatus(UUID testId, ReadingTestStatus status) {
        ReadingTest test = findTestOrThrow(testId);
        test.setStatus(status);
        ReadingTest saved = readingTestRepository.saveAndFlush(test);
        return adminReadingRepository.findAdminTestSummaryById(testId)
                .orElseGet(() -> toFallbackSummaryDto(saved));
    }

    /**
     * Executes a bulk administrative action across the specified reading tests.
     *
     * @param req bulk action request payload
     * @return affected row count summary
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public AdminReadingBulkActionResponseDto bulkAction(AdminReadingBulkActionRequestDto req) {
        List<UUID> distinctIds = req.getTestIds() == null
                ? List.of()
                : req.getTestIds().stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            throw new ParroTalkException(
                    "At least one valid reading test ID is required.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        long affected = switch (req.getAction()) {
            case SET_PUBLIC -> adminReadingRepository.bulkUpdateVisibility(distinctIds, ReadingTestVisibility.PUBLIC);
            case SET_PRIVATE -> adminReadingRepository.bulkUpdateVisibility(distinctIds, ReadingTestVisibility.PRIVATE);
            case SET_READY -> adminReadingRepository.bulkUpdateStatus(distinctIds, ReadingTestStatus.READY);
            case UPDATE_METADATA -> {
                boolean updateCategory = req.getCategory() != null;
                boolean updateCefrLevel = req.getCefrLevel() != null;
                if (!updateCategory && !updateCefrLevel) {
                    throw new ParroTalkException(
                            "At least one metadata field (category or cefrLevel) must be provided.",
                            ErrorCode.VALIDATION_ERROR.name(),
                            HttpStatus.BAD_REQUEST);
                }
                yield adminReadingRepository.bulkUpdateMetadata(
                        distinctIds,
                        updateCategory,
                        StringUtils.trimToNull(req.getCategory()),
                        updateCefrLevel,
                        normalizeCefrLevel(req.getCefrLevel()));
            }
            case DELETE -> {
                adminReadingRepository.softDeleteSessionsByTestIds(distinctIds);
                yield adminReadingRepository.softDeleteTestsByIds(distinctIds);
            }
        };

        return AdminReadingBulkActionResponseDto.builder()
                .affectedCount(affected)
                .build();
    }

    /**
     * Soft-deletes a reading test and all of its associated practice sessions.
     *
     * @param testId reading test ID
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.READING_PUBLIC_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.READING_CATEGORIES_CACHE, allEntries = true)
    })
    public void deleteTest(UUID testId) {
        findTestOrThrow(testId);
        adminReadingRepository.softDeleteSessionsByTestIds(List.of(testId));
        adminReadingRepository.softDeleteTestsByIds(List.of(testId));
    }

    /**
     * Lists paginated non-deleted reading sessions associated with a reading test.
     *
     * @param testId reading test ID
     * @param status optional session status filter
     * @param page   zero-based page index
     * @param size   page size (clamped 1..100)
     * @return paginated admin reading session DTOs
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminReadingSessionDto> listTestSessions(
            UUID testId,
            ReadingSessionStatus status,
            int page,
            int size) {
        if (!readingTestRepository.existsById(testId)) {
            throw new ParroTalkException(ErrorCode.READING_TEST_NOT_FOUND);
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Page<AdminReadingSessionDto> result = adminReadingRepository.findSessionsByTestId(
                testId, status, safePage, safeSize);
        return PageResponse.<AdminReadingSessionDto>builder()
                .content(result.getContent())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    /**
     * Permanently deletes a reading session by ID.
     *
     * @param sessionId reading session ID
     */
    @Transactional
    public void deleteSession(UUID sessionId) {
        int deleted = adminReadingRepository.hardDeleteSessionById(sessionId);
        if (deleted == 0) {
            throw new ParroTalkException(ErrorCode.READING_SESSION_NOT_FOUND);
        }
    }

    private ReadingTest persistAdminTest(
            ReadingParsedStructureValidator.NormalizedReadingTest normalized,
            String sourceFileName,
            String category,
            String cefrLevel,
            ReadingTestVisibility visibility,
            User admin) {
        ReadingTest entity = ReadingTest.builder()
                .owner(admin)
                .title(normalized.getTitle())
                .testType(normalized.getTestType())
                .visibility(visibility)
                .status(ReadingTestStatus.READY)
                .sourceType(ReadingSourceType.ADMIN_CREATED)
                .sourceFileName(sourceFileName)
                .passageCount(normalized.getPassages().size())
                .totalQuestions(normalized.getTotalQuestions())
                .recommendedTimeMinutes(normalized.getRecommendedTimeMinutes())
                .answerSource(normalized.getAnswerSource())
                .passagesJson(writeJson(normalized.getPassages()))
                .questionGroupsJson(writeJson(normalized.getQuestionGroups()))
                .answerKeyJson(writeJson(normalized.getAnswerKey()))
                .questionTypeTags(normalized.getQuestionTypeTags())
                .category(StringUtils.trimToNull(category))
                .cefrLevel(normalizeCefrLevel(cefrLevel))
                .build();
        return readingTestRepository.save(entity);
    }

    private ReadingTest findTestOrThrow(UUID testId) {
        return readingTestRepository.findById(testId)
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_TEST_NOT_FOUND));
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

    private AdminReadingTestSummaryDto toFallbackSummaryDto(ReadingTest test) {
        User owner = test.getOwner();
        return AdminReadingTestSummaryDto.builder()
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
                .questionTypeTags(parseTagsList(test.getQuestionTypeTags()))
                .category(test.getCategory())
                .cefrLevel(test.getCefrLevel())
                .ownerId(owner != null ? owner.getId() : null)
                .ownerName(owner != null ? owner.getFullName() : null)
                .ownerEmail(owner != null ? owner.getEmail() : null)
                .sessionCount(0L)
                .inProgressSessionCount(0L)
                .submittedSessionCount(0L)
                .createdAt(test.getCreatedAt())
                .updatedAt(test.getUpdatedAt())
                .build();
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

    private <T> List<T> readJsonList(String json, TypeReference<List<T>> typeRef) {
        if (StringUtils.isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            List<T> result = objectMapper.readValue(json, typeRef);
            return result != null ? result : new ArrayList<>();
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize reading JSON list: {}", e.getMessage());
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

    private List<String> parseTagsList(String tags) {
        if (StringUtils.isBlank(tags)) {
            return List.of();
        }
        return Arrays.stream(tags.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    private String normalizeCefrLevel(String cefrLevel) {
        String trimmed = StringUtils.trimToNull(cefrLevel);
        if (trimmed == null) {
            return null;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (!ALLOWED_CEFR_LEVELS.contains(upper)) {
            throw new ParroTalkException(
                    "Invalid CEFR level '" + trimmed + "'. Allowed values: A1, A2, B1, B2, C1, C2.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        return upper;
    }
}
