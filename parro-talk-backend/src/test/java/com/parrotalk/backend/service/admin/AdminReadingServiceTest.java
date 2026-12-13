package com.parrotalk.backend.service.admin;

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
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingBulkActionResponseDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingPasteUploadRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingSessionDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingStatsDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestListRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestSummaryDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestUpdateRequestDto;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingParagraphDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingStructureVerificationDto;
import com.parrotalk.backend.dto.reading.ReadingTestDetailDto;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.AdminReadingRepository;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.service.reading.ReadingDocumentExtractor;
import com.parrotalk.backend.service.reading.ReadingParsedStructureValidator;
import com.parrotalk.backend.service.reading.ReadingParserAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdminReadingService}.
 */
class AdminReadingServiceTest {

    private ReadingTestRepository readingTestRepository;
    private AdminReadingRepository adminReadingRepository;
    private ReadingDocumentExtractor documentExtractor;
    private ReadingParserAiService parserAiService;
    private ReadingParsedStructureValidator structureValidator;
    private ObjectMapper objectMapper;
    private TransactionTemplate transactionTemplate;
    private AdminReadingService service;

    private User admin;

    @BeforeEach
    void setUp() {
        readingTestRepository = mock(ReadingTestRepository.class);
        adminReadingRepository = mock(AdminReadingRepository.class);
        documentExtractor = mock(ReadingDocumentExtractor.class);
        parserAiService = mock(ReadingParserAiService.class);
        structureValidator = mock(ReadingParsedStructureValidator.class);
        objectMapper = new ObjectMapper();
        transactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(mock(TransactionStatus.class));
            }
        };

        service = new AdminReadingService(
                readingTestRepository,
                adminReadingRepository,
                documentExtractor,
                parserAiService,
                structureValidator,
                objectMapper,
                transactionTemplate);

        admin = User.builder()
                .id(UUID.randomUUID())
                .email("admin@parrotalk.io")
                .fullName("Admin User")
                .role(Role.ADMIN)
                .build();
    }

    @Test
    void getStatsDelegatesToRepository() {
        AdminReadingStatsDto expected = AdminReadingStatsDto.builder()
                .totalTests(12)
                .publicTests(8)
                .privateTests(4)
                .pendingReviewTests(2)
                .missingAnswerKeyTests(1)
                .totalSessions(40)
                .inProgressSessions(5)
                .submittedSessions(35)
                .build();
        when(adminReadingRepository.getStats()).thenReturn(expected);

        AdminReadingStatsDto actual = service.getStats();

        assertEquals(expected, actual);
        verify(adminReadingRepository).getStats();
    }

    @Test
    void listTestsMapsPageToPageResponse() {
        AdminReadingTestListRequestDto req = AdminReadingTestListRequestDto.builder()
                .search("cambridge")
                .page(0)
                .size(15)
                .build();
        AdminReadingTestSummaryDto row = AdminReadingTestSummaryDto.builder()
                .id(UUID.randomUUID())
                .title("Cambridge 18 Test 1")
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.READY)
                .sessionCount(5L)
                .build();
        when(adminReadingRepository.findAdminTestSummaries(req))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 15), 1));

        PageResponse<AdminReadingTestSummaryDto> page = service.listTests(req);

        assertEquals(1, page.getTotalElements());
        assertEquals(1, page.getContent().size());
        assertEquals("Cambridge 18 Test 1", page.getContent().get(0).getTitle());
    }

    @Test
    void listCategoriesReturnsRepositoryResults() {
        when(adminReadingRepository.findDistinctCategories())
                .thenReturn(List.of("Cambridge 17", "Cambridge 18"));

        List<String> categories = service.listCategories();

        assertEquals(List.of("Cambridge 17", "Cambridge 18"), categories);
    }

    @Test
    void uploadFilePersistsAdminCreatedReadyPublicTestWithoutQuotaCheck() {
        MockMultipartFile file = new MockMultipartFile("file", "cam19.pdf", "application/pdf", "pdf".getBytes());
        ReadingDocumentExtractor.ExtractedDocument extracted = ReadingDocumentExtractor.ExtractedDocument.builder()
                .text("Passage 1 text")
                .sourceType(ReadingSourceType.PDF_UPLOAD)
                .originalFilename("cam19.pdf")
                .build();
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = sampleNormalizedTest("Cambridge 19 Test 1");

        when(documentExtractor.extract(file)).thenReturn(extracted);
        when(parserAiService.parseDocument(extracted, "Custom Title", ReadingTestType.ACADEMIC, "1. TRUE", admin))
                .thenReturn(normalized);
        when(readingTestRepository.save(any(ReadingTest.class))).thenAnswer(inv -> {
            ReadingTest t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        ReadingStructureVerificationDto result = service.uploadFile(
                file, "Custom Title", ReadingTestType.ACADEMIC, "  Cambridge 19  ", " c1 ", null, "1. TRUE", admin);

        ArgumentCaptor<ReadingTest> captor = ArgumentCaptor.forClass(ReadingTest.class);
        verify(readingTestRepository).save(captor.capture());
        verify(readingTestRepository, never()).countUploadsByOwnerSince(any(), any());

        ReadingTest saved = captor.getValue();
        assertEquals(ReadingSourceType.ADMIN_CREATED, saved.getSourceType());
        assertEquals(ReadingTestVisibility.PUBLIC, saved.getVisibility());
        assertEquals(ReadingTestStatus.READY, saved.getStatus());
        assertEquals("Cambridge 19", saved.getCategory());
        assertEquals("C1", saved.getCefrLevel());
        assertEquals("cam19.pdf", saved.getSourceFileName());
        assertEquals(admin, saved.getOwner());

        assertNotNull(result.getTestId());
        assertEquals(ReadingSourceType.ADMIN_CREATED, result.getSourceType());
        assertEquals(ReadingTestStatus.READY, result.getStatus());
        assertEquals(1, result.getAnsweredCount());
    }

    @Test
    void uploadPastedTextRespectsExplicitVisibility() {
        AdminReadingPasteUploadRequestDto req = AdminReadingPasteUploadRequestDto.builder()
                .rawText("Passage 1 content...")
                .title("Draft Passage")
                .testType(ReadingTestType.GENERAL_TRAINING)
                .category("General Practice")
                .cefrLevel("b2")
                .visibility(ReadingTestVisibility.PRIVATE)
                .build();
        ReadingDocumentExtractor.ExtractedDocument extracted = ReadingDocumentExtractor.ExtractedDocument.builder()
                .text(req.getRawText())
                .sourceType(ReadingSourceType.TEXT_PASTE)
                .originalFilename("pasted-reading.txt")
                .build();
        ReadingParsedStructureValidator.NormalizedReadingTest normalized = sampleNormalizedTest("Draft Passage");

        when(documentExtractor.extractPlainText(req.getRawText(), ReadingSourceType.TEXT_PASTE, "pasted-reading.txt"))
                .thenReturn(extracted);
        when(parserAiService.parseDocument(extracted, "Draft Passage", ReadingTestType.GENERAL_TRAINING, null, admin))
                .thenReturn(normalized);
        when(readingTestRepository.save(any(ReadingTest.class))).thenAnswer(inv -> {
            ReadingTest t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        ReadingStructureVerificationDto result = service.uploadPastedText(req, admin);

        ArgumentCaptor<ReadingTest> captor = ArgumentCaptor.forClass(ReadingTest.class);
        verify(readingTestRepository).save(captor.capture());
        ReadingTest saved = captor.getValue();
        assertEquals(ReadingSourceType.ADMIN_CREATED, saved.getSourceType());
        assertEquals(ReadingTestVisibility.PRIVATE, saved.getVisibility());
        assertEquals(ReadingTestStatus.READY, saved.getStatus());
        assertEquals("B2", saved.getCefrLevel());
        assertNull(saved.getSourceFileName());
        assertEquals(ReadingTestVisibility.PRIVATE, result.getVisibility());
    }

    @Test
    void getTestDetailAlwaysIncludesAnswerKey() throws Exception {
        UUID testId = UUID.randomUUID();
        ReadingTest entity = sampleReadingTestEntity(testId);
        when(readingTestRepository.findById(testId)).thenReturn(Optional.of(entity));

        ReadingTestDetailDto detail = service.getTestDetail(testId);

        assertEquals(testId, detail.getId());
        assertTrue(detail.isOwner());
        assertNotNull(detail.getAnswerKey());
        assertEquals(1, detail.getAnswerKey().size());
        assertEquals("TRUE", detail.getAnswerKey().get(0).getCorrectAnswer());
    }

    @Test
    void getTestDetailThrowsWhenNotFound() {
        UUID missingId = UUID.randomUUID();
        when(readingTestRepository.findById(missingId)).thenReturn(Optional.empty());

        ParroTalkException ex = assertThrows(ParroTalkException.class, () -> service.getTestDetail(missingId));
        assertEquals(ErrorCode.READING_TEST_NOT_FOUND.name(), ex.getErrorCode());
    }

    @Test
    void updateTestNormalizesAndUpdatesAllFieldsIncludingStatusAndVisibility() throws Exception {
        UUID testId = UUID.randomUUID();
        ReadingTest existing = sampleReadingTestEntity(testId);
        when(readingTestRepository.findById(testId)).thenReturn(Optional.of(existing));

        ReadingParsedStructureValidator.NormalizedReadingTest normalized = sampleNormalizedTest("Updated Title");
        AdminReadingTestUpdateRequestDto req = AdminReadingTestUpdateRequestDto.builder()
                .title("Updated Title")
                .testType(ReadingTestType.ACADEMIC)
                .category("  IELTS Plus  ")
                .cefrLevel("c2")
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.PENDING_REVIEW)
                .recommendedTimeMinutes(45)
                .passages(normalized.getPassages())
                .questionGroups(normalized.getQuestionGroups())
                .answerKey(normalized.getAnswerKey())
                .build();

        when(structureValidator.normalize(
                eq("Updated Title"),
                eq(ReadingTestType.ACADEMIC),
                eq(req.getPassages()),
                eq(req.getQuestionGroups()),
                eq(req.getAnswerKey()),
                eq(List.of())))
                .thenReturn(normalized);
        when(readingTestRepository.save(any(ReadingTest.class))).thenAnswer(inv -> inv.getArgument(0));

        ReadingStructureVerificationDto result = service.updateTest(testId, req);

        assertEquals("Updated Title", existing.getTitle());
        assertEquals("IELTS Plus", existing.getCategory());
        assertEquals("C2", existing.getCefrLevel());
        assertEquals(ReadingTestVisibility.PUBLIC, existing.getVisibility());
        assertEquals(ReadingTestStatus.PENDING_REVIEW, existing.getStatus());
        assertEquals(45, existing.getRecommendedTimeMinutes());
        assertEquals(ReadingAnswerSource.USER_PROVIDED, existing.getAnswerSource());
        assertEquals(ReadingTestStatus.PENDING_REVIEW, result.getStatus());
    }

    @Test
    void updateVisibilityAndStatusReturnRefreshedSummary() throws Exception {
        UUID testId = UUID.randomUUID();
        ReadingTest existing = sampleReadingTestEntity(testId);
        when(readingTestRepository.findById(testId)).thenReturn(Optional.of(existing));
        when(readingTestRepository.saveAndFlush(existing)).thenReturn(existing);

        AdminReadingTestSummaryDto refreshed = AdminReadingTestSummaryDto.builder()
                .id(testId)
                .title(existing.getTitle())
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.PENDING_REVIEW)
                .sessionCount(3L)
                .build();
        when(adminReadingRepository.findAdminTestSummaryById(testId)).thenReturn(Optional.of(refreshed));

        AdminReadingTestSummaryDto visResult = service.updateVisibility(testId, ReadingTestVisibility.PUBLIC);
        assertEquals(ReadingTestVisibility.PUBLIC, existing.getVisibility());
        assertEquals(3L, visResult.getSessionCount());

        AdminReadingTestSummaryDto statusResult = service.updateStatus(testId, ReadingTestStatus.PENDING_REVIEW);
        assertEquals(ReadingTestStatus.PENDING_REVIEW, existing.getStatus());
        assertEquals(ReadingTestStatus.PENDING_REVIEW, statusResult.getStatus());
    }

    @Test
    void bulkActionExecutesAllSupportedActions() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        List<UUID> ids = List.of(id1, id2);

        when(adminReadingRepository.bulkUpdateVisibility(ids, ReadingTestVisibility.PUBLIC)).thenReturn(2);
        AdminReadingBulkActionResponseDto r1 = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(List.of(id1, id2, id1))
                .action(AdminReadingBulkActionRequestDto.Action.SET_PUBLIC)
                .build());
        assertEquals(2L, r1.getAffectedCount());

        when(adminReadingRepository.bulkUpdateVisibility(ids, ReadingTestVisibility.PRIVATE)).thenReturn(2);
        AdminReadingBulkActionResponseDto r2 = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(ids)
                .action(AdminReadingBulkActionRequestDto.Action.SET_PRIVATE)
                .build());
        assertEquals(2L, r2.getAffectedCount());

        when(adminReadingRepository.bulkUpdateStatus(ids, ReadingTestStatus.READY)).thenReturn(2);
        AdminReadingBulkActionResponseDto r3 = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(ids)
                .action(AdminReadingBulkActionRequestDto.Action.SET_READY)
                .build());
        assertEquals(2L, r3.getAffectedCount());

        when(adminReadingRepository.bulkUpdateMetadata(ids, true, "Cam 18", true, "B2")).thenReturn(2);
        AdminReadingBulkActionResponseDto r4 = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(ids)
                .action(AdminReadingBulkActionRequestDto.Action.UPDATE_METADATA)
                .category("  Cam 18  ")
                .cefrLevel(" b2 ")
                .build());
        assertEquals(2L, r4.getAffectedCount());

        when(adminReadingRepository.softDeleteSessionsByTestIds(ids)).thenReturn(5);
        when(adminReadingRepository.softDeleteTestsByIds(ids)).thenReturn(2);
        AdminReadingBulkActionResponseDto r5 = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(ids)
                .action(AdminReadingBulkActionRequestDto.Action.DELETE)
                .build());
        assertEquals(2L, r5.getAffectedCount());
        verify(adminReadingRepository).softDeleteSessionsByTestIds(ids);
        verify(adminReadingRepository).softDeleteTestsByIds(ids);
    }

    @Test
    void bulkActionUpdateMetadataRejectsWhenBothFieldsMissing() {
        AdminReadingBulkActionRequestDto req = AdminReadingBulkActionRequestDto.builder()
                .testIds(List.of(UUID.randomUUID()))
                .action(AdminReadingBulkActionRequestDto.Action.UPDATE_METADATA)
                .build();

        ParroTalkException ex = assertThrows(ParroTalkException.class, () -> service.bulkAction(req));
        assertEquals(ErrorCode.VALIDATION_ERROR.name(), ex.getErrorCode());
    }

    @Test
    void bulkActionUpdateMetadataClearsBlankCategoryAndCefrLevelToNull() {
        UUID id1 = UUID.randomUUID();
        List<UUID> ids = List.of(id1);
        when(adminReadingRepository.bulkUpdateMetadata(ids, true, null, true, null)).thenReturn(1);

        AdminReadingBulkActionResponseDto response = service.bulkAction(AdminReadingBulkActionRequestDto.builder()
                .testIds(ids)
                .action(AdminReadingBulkActionRequestDto.Action.UPDATE_METADATA)
                .category("")
                .cefrLevel("   ")
                .build());

        assertEquals(1L, response.getAffectedCount());
        verify(adminReadingRepository).bulkUpdateMetadata(ids, true, null, true, null);
    }

    @Test
    void bulkActionUpdateMetadataRejectsInvalidCefrLevel() {
        AdminReadingBulkActionRequestDto req = AdminReadingBulkActionRequestDto.builder()
                .testIds(List.of(UUID.randomUUID()))
                .action(AdminReadingBulkActionRequestDto.Action.UPDATE_METADATA)
                .cefrLevel("BAND 9")
                .build();

        ParroTalkException ex = assertThrows(ParroTalkException.class, () -> service.bulkAction(req));
        assertEquals(ErrorCode.VALIDATION_ERROR.name(), ex.getErrorCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatusCode());
        verify(adminReadingRepository, never()).bulkUpdateMetadata(any(), eq(true), any(), eq(true), any());
    }

    @Test
    void uploadFileRejectsInvalidCefrLevelBeforeCallingAi() {
        MockMultipartFile file = new MockMultipartFile("file", "cam19.pdf", "application/pdf", "pdf".getBytes());

        ParroTalkException ex = assertThrows(ParroTalkException.class, () -> service.uploadFile(
                file, "Title", ReadingTestType.ACADEMIC, "Cambridge 19", "INVALID", null, null, admin));

        assertEquals(ErrorCode.VALIDATION_ERROR.name(), ex.getErrorCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatusCode());
        verify(documentExtractor, never()).extract(any());
        verify(parserAiService, never()).parseDocument(any(), any(), any(), any(), any());
    }

    @Test
    void deleteTestSoftDeletesSessionsAndTest() throws Exception {
        UUID testId = UUID.randomUUID();
        when(readingTestRepository.findById(testId)).thenReturn(Optional.of(sampleReadingTestEntity(testId)));

        service.deleteTest(testId);

        verify(adminReadingRepository).softDeleteSessionsByTestIds(List.of(testId));
        verify(adminReadingRepository).softDeleteTestsByIds(List.of(testId));
    }

    @Test
    void listTestSessionsChecksTestExistenceAndReturnsPage() {
        UUID testId = UUID.randomUUID();
        when(readingTestRepository.existsById(testId)).thenReturn(true);

        AdminReadingSessionDto sessionDto = AdminReadingSessionDto.builder()
                .sessionId(UUID.randomUUID())
                .testId(testId)
                .userId(UUID.randomUUID())
                .userName("Jane Doe")
                .userEmail("jane@example.com")
                .mode(ReadingPracticeMode.EXAM)
                .timerMode(ReadingTimerMode.COUNTDOWN)
                .selectedPassages(List.of(1, 2, 3))
                .elapsedSeconds(600)
                .status(ReadingSessionStatus.IN_PROGRESS)
                .answeredCount(12)
                .createdAt(LocalDateTime.now())
                .build();
        when(adminReadingRepository.findSessionsByTestId(testId, ReadingSessionStatus.IN_PROGRESS, 0, 15))
                .thenReturn(new PageImpl<>(List.of(sessionDto), PageRequest.of(0, 15), 1));

        PageResponse<AdminReadingSessionDto> page = service.listTestSessions(
                testId, ReadingSessionStatus.IN_PROGRESS, 0, 15);

        assertEquals(1, page.getTotalElements());
        assertEquals("Jane Doe", page.getContent().get(0).getUserName());
        assertEquals(12, page.getContent().get(0).getAnsweredCount());
    }

    @Test
    void listTestSessionsThrowsWhenTestNotFound() {
        UUID missingId = UUID.randomUUID();
        when(readingTestRepository.existsById(missingId)).thenReturn(false);

        ParroTalkException ex = assertThrows(ParroTalkException.class,
                () -> service.listTestSessions(missingId, null, 0, 15));
        assertEquals(ErrorCode.READING_TEST_NOT_FOUND.name(), ex.getErrorCode());
    }

    @Test
    void deleteSessionHardDeletesAndThrowsWhenMissing() {
        UUID sessionId = UUID.randomUUID();
        when(adminReadingRepository.hardDeleteSessionById(sessionId)).thenReturn(1);
        service.deleteSession(sessionId);
        verify(adminReadingRepository).hardDeleteSessionById(sessionId);

        UUID missingSessionId = UUID.randomUUID();
        when(adminReadingRepository.hardDeleteSessionById(missingSessionId)).thenReturn(0);
        ParroTalkException ex = assertThrows(ParroTalkException.class,
                () -> service.deleteSession(missingSessionId));
        assertEquals(ErrorCode.READING_SESSION_NOT_FOUND.name(), ex.getErrorCode());
    }

    private ReadingParsedStructureValidator.NormalizedReadingTest sampleNormalizedTest(String title) {
        ReadingPassageDto passage = ReadingPassageDto.builder()
                .passageNumber(1)
                .title("Passage 1")
                .paragraphs(List.of(ReadingParagraphDto.builder()
                        .id("A")
                        .label("A")
                        .text("This is a sample IELTS reading passage paragraph.")
                        .build()))
                .build();
        ReadingQuestionGroupDto group = ReadingQuestionGroupDto.builder()
                .groupId("g1")
                .passageNumber(1)
                .questionType(ReadingQuestionType.TRUE_FALSE_NOT_GIVEN)
                .startQuestion(1)
                .endQuestion(1)
                .instruction("Do the following statements agree with the information?")
                .questions(List.of(ReadingQuestionItemDto.builder()
                        .questionNumber(1)
                        .prompt("The passage is a sample.")
                        .build()))
                .build();
        ReadingAnswerSpecDto answer = ReadingAnswerSpecDto.builder()
                .questionNumber(1)
                .correctAnswer("TRUE")
                .aiGenerated(false)
                .build();

        return ReadingParsedStructureValidator.NormalizedReadingTest.builder()
                .title(title)
                .testType(ReadingTestType.ACADEMIC)
                .passages(List.of(passage))
                .questionGroups(List.of(group))
                .answerKey(List.of(answer))
                .answerSource(ReadingAnswerSource.EXTRACTED)
                .totalQuestions(1)
                .recommendedTimeMinutes(20)
                .questionTypeTags("TRUE_FALSE_NOT_GIVEN")
                .build();
    }

    private ReadingTest sampleReadingTestEntity(UUID id) throws Exception {
        ReadingParsedStructureValidator.NormalizedReadingTest norm = sampleNormalizedTest("Sample Test");
        return ReadingTest.builder()
                .id(id)
                .owner(admin)
                .title(norm.getTitle())
                .testType(ReadingTestType.ACADEMIC)
                .visibility(ReadingTestVisibility.PRIVATE)
                .status(ReadingTestStatus.READY)
                .sourceType(ReadingSourceType.ADMIN_CREATED)
                .passageCount(1)
                .totalQuestions(1)
                .recommendedTimeMinutes(20)
                .answerSource(ReadingAnswerSource.EXTRACTED)
                .passagesJson(objectMapper.writeValueAsString(norm.getPassages()))
                .questionGroupsJson(objectMapper.writeValueAsString(norm.getQuestionGroups()))
                .answerKeyJson(objectMapper.writeValueAsString(norm.getAnswerKey()))
                .questionTypeTags(norm.getQuestionTypeTags())
                .build();
    }
}
