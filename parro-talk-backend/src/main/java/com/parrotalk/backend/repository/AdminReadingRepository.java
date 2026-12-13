package com.parrotalk.backend.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import com.parrotalk.backend.dto.admin.reading.AdminReadingSessionDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingStatsDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestListRequestDto;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestSummaryDto;
import com.parrotalk.backend.util.LikePatternUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Custom JPA/native-SQL repository for administrative IELTS Reading queries,
 * KPI statistics, bulk updates, session inspection, and session deletion.
 *
 * @author MinhTuMTN
 */
@Repository
@Slf4j
@RequiredArgsConstructor
public class AdminReadingRepository {

    private static final String SUMMARY_SELECT_CLAUSE = """
            SELECT t.id,
                   t.title,
                   t.test_type,
                   t.visibility,
                   t.status,
                   t.source_type,
                   t.source_file_name,
                   t.passage_count,
                   t.total_questions,
                   t.recommended_time_minutes,
                   t.answer_source,
                   t.question_type_tags,
                   t.category,
                   t.cefr_level,
                   t.owner_id,
                   u.full_name,
                   u.email,
                   COALESCE(sc.session_count, 0),
                   COALESCE(sc.in_progress_count, 0),
                   COALESCE(sc.submitted_count, 0),
                   t.created_at,
                   t.updated_at
            FROM reading_tests t
            LEFT JOIN users u ON u.id = t.owner_id
            LEFT JOIN (
                SELECT s.test_id,
                       COUNT(*) AS session_count,
                       SUM(CASE WHEN s.status = 'IN_PROGRESS' THEN 1 ELSE 0 END) AS in_progress_count,
                       SUM(CASE WHEN s.status = 'SUBMITTED' THEN 1 ELSE 0 END) AS submitted_count
                FROM reading_sessions s
                WHERE s.is_deleted = false
                GROUP BY s.test_id
            ) sc ON sc.test_id = t.id
            """;

    @PersistenceContext
    private EntityManager entityManager;

    /** JSON mapper for lightweight deserialization of session passage/answer columns */
    private final ObjectMapper objectMapper;

    /**
     * Computes aggregate reading test and session KPI statistics across all non-deleted records.
     *
     * @return admin reading KPI metrics
     */
    public AdminReadingStatsDto getStats() {
        Object[] testRow = (Object[]) entityManager.createNativeQuery("""
                SELECT COUNT(*),
                       COALESCE(SUM(CASE WHEN visibility = 'PUBLIC' THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN visibility = 'PRIVATE' THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN status = 'PENDING_REVIEW' THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN answer_source = 'MISSING' THEN 1 ELSE 0 END), 0)
                FROM reading_tests
                WHERE is_deleted = false
                """).getSingleResult();

        Object[] sessionRow = (Object[]) entityManager.createNativeQuery("""
                SELECT COUNT(*),
                       COALESCE(SUM(CASE WHEN status = 'IN_PROGRESS' THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN status = 'SUBMITTED' THEN 1 ELSE 0 END), 0)
                FROM reading_sessions
                WHERE is_deleted = false
                """).getSingleResult();

        return AdminReadingStatsDto.builder()
                .totalTests(toLong(testRow[0]))
                .publicTests(toLong(testRow[1]))
                .privateTests(toLong(testRow[2]))
                .pendingReviewTests(toLong(testRow[3]))
                .missingAnswerKeyTests(toLong(testRow[4]))
                .totalSessions(toLong(sessionRow[0]))
                .inProgressSessions(toLong(sessionRow[1]))
                .submittedSessions(toLong(sessionRow[2]))
                .build();
    }

    /**
     * Queries paginated reading test summaries with optional admin filters, owner info,
     * and per-test session counts. Skips heavy JSON content columns.
     *
     * @param request filter, sorting, and pagination parameters
     * @return page of admin reading test summary DTOs
     */
    @SuppressWarnings("unchecked")
    public Page<AdminReadingTestSummaryDto> findAdminTestSummaries(AdminReadingTestListRequestDto request) {
        int page = Math.max(0, request.getPage());
        int size = Math.min(100, Math.max(1, request.getSize()));
        Pageable pageable = PageRequest.of(page, size);

        StringBuilder where = new StringBuilder(" WHERE t.is_deleted = false ");
        Map<String, Object> params = new LinkedHashMap<>();

        if (StringUtils.isNotBlank(request.getSearch())) {
            where.append("""
                     AND (
                        LOWER(t.title) LIKE :search ESCAPE '\\'
                        OR LOWER(COALESCE(t.category, '')) LIKE :search ESCAPE '\\'
                        OR LOWER(COALESCE(u.full_name, '')) LIKE :search ESCAPE '\\'
                        OR LOWER(COALESCE(u.email, '')) LIKE :search ESCAPE '\\'
                     )
                    """);
            params.put("search", LikePatternUtils.containsIgnoreCase(request.getSearch()));
        }
        if (request.getVisibility() != null) {
            where.append(" AND t.visibility = :visibility ");
            params.put("visibility", request.getVisibility().name());
        }
        if (request.getStatus() != null) {
            where.append(" AND t.status = :status ");
            params.put("status", request.getStatus().name());
        }
        if (request.getTestType() != null) {
            where.append(" AND t.test_type = :testType ");
            params.put("testType", request.getTestType().name());
        }
        if (StringUtils.isNotBlank(request.getCategory())) {
            where.append(" AND TRIM(t.category) = :category ");
            params.put("category", request.getCategory().trim());
        }
        if (StringUtils.isNotBlank(request.getCefrLevel())) {
            where.append(" AND UPPER(t.cefr_level) = :cefrLevel ");
            params.put("cefrLevel", request.getCefrLevel().trim().toUpperCase(Locale.ROOT));
        }
        if (request.getAnswerSource() != null) {
            where.append(" AND t.answer_source = :answerSource ");
            params.put("answerSource", request.getAnswerSource().name());
        }

        String orderClause = buildOrderByClause(request.getSortBy(), request.getSortDir());

        Query dataQuery = entityManager.createNativeQuery(SUMMARY_SELECT_CLAUSE + where + orderClause);
        params.forEach(dataQuery::setParameter);
        dataQuery.setFirstResult((int) pageable.getOffset());
        dataQuery.setMaxResults(pageable.getPageSize());

        List<Object[]> rows = dataQuery.getResultList();
        List<AdminReadingTestSummaryDto> content = rows.stream()
                .map(this::mapTestSummaryRow)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            String countSql = "SELECT COUNT(*) FROM reading_tests t LEFT JOIN users u ON u.id = t.owner_id " + where;
            Query countQuery = entityManager.createNativeQuery(countSql);
            params.forEach(countQuery::setParameter);
            total = toLong(countQuery.getSingleResult());
        }

        return new PageImpl<>(content, pageable, total);
    }

    /**
     * Fetches a single admin reading test summary by ID, including owner info and session counts.
     *
     * @param testId reading test ID
     * @return optional admin test summary DTO
     */
    @SuppressWarnings("unchecked")
    public Optional<AdminReadingTestSummaryDto> findAdminTestSummaryById(UUID testId) {
        Query query = entityManager.createNativeQuery(
                SUMMARY_SELECT_CLAUSE + " WHERE t.is_deleted = false AND t.id = :testId ");
        query.setParameter("testId", testId);
        List<Object[]> rows = query.getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(mapTestSummaryRow(rows.get(0)));
    }

    /**
     * Lists distinct non-blank categories across all non-deleted reading tests, sorted alphabetically.
     *
     * @return sorted list of distinct category names
     */
    public List<String> findDistinctCategories() {
        return entityManager.createQuery("""
                SELECT DISTINCT TRIM(t.category)
                FROM ReadingTest t
                WHERE t.category IS NOT NULL
                  AND TRIM(t.category) <> ''
                ORDER BY TRIM(t.category) ASC
                """, String.class).getResultList();
    }

    /**
     * Lists paginated non-deleted reading sessions for a given test, including user attribution.
     *
     * @param testId reading test ID
     * @param status optional session status filter
     * @param page   zero-based page index
     * @param size   page size
     * @return paginated admin reading session DTOs
     */
    @SuppressWarnings("unchecked")
    public Page<AdminReadingSessionDto> findSessionsByTestId(
            UUID testId,
            ReadingSessionStatus status,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);

        StringBuilder where = new StringBuilder(" WHERE s.is_deleted = false AND s.test_id = :testId ");
        if (status != null) {
            where.append(" AND s.status = :status ");
        }

        String dataSql = """
                SELECT s.id,
                       s.test_id,
                       s.user_id,
                       u.full_name,
                       u.email,
                       s.mode,
                       s.timer_mode,
                       s.selected_passages_json,
                       s.elapsed_seconds,
                       s.time_limit_seconds,
                       s.status,
                       s.user_answers_json,
                       s.correct_count,
                       s.total_questions,
                       s.accuracy_percent,
                       s.estimated_band,
                       s.created_at,
                       s.updated_at,
                       s.submitted_at
                FROM reading_sessions s
                LEFT JOIN users u ON u.id = s.user_id
                """ + where + " ORDER BY s.created_at DESC, s.id DESC ";

        Query dataQuery = entityManager.createNativeQuery(dataSql);
        dataQuery.setParameter("testId", testId);
        if (status != null) {
            dataQuery.setParameter("status", status.name());
        }
        dataQuery.setFirstResult((int) pageable.getOffset());
        dataQuery.setMaxResults(pageable.getPageSize());

        List<Object[]> rows = dataQuery.getResultList();
        List<AdminReadingSessionDto> content = rows.stream()
                .map(this::mapSessionRow)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            Query countQuery = entityManager.createNativeQuery(
                    "SELECT COUNT(*) FROM reading_sessions s " + where);
            countQuery.setParameter("testId", testId);
            if (status != null) {
                countQuery.setParameter("status", status.name());
            }
            total = toLong(countQuery.getSingleResult());
        }

        return new PageImpl<>(content, pageable, total);
    }

    /**
     * Bulk-updates visibility for the specified non-deleted reading tests.
     *
     * @param testIds    target reading test IDs
     * @param visibility target visibility
     * @return number of affected rows
     */
    public int bulkUpdateVisibility(List<UUID> testIds, ReadingTestVisibility visibility) {
        entityManager.flush();
        int updated = entityManager.createNativeQuery("""
                UPDATE reading_tests
                SET visibility = :visibility, updated_at = CURRENT_TIMESTAMP
                WHERE id IN (:testIds) AND is_deleted = false
                """)
                .setParameter("visibility", visibility.name())
                .setParameter("testIds", testIds)
                .executeUpdate();
        entityManager.clear();
        return updated;
    }

    /**
     * Bulk-updates readiness status for the specified non-deleted reading tests.
     *
     * @param testIds target reading test IDs
     * @param status  target status
     * @return number of affected rows
     */
    public int bulkUpdateStatus(List<UUID> testIds, ReadingTestStatus status) {
        entityManager.flush();
        int updated = entityManager.createNativeQuery("""
                UPDATE reading_tests
                SET status = :status, updated_at = CURRENT_TIMESTAMP
                WHERE id IN (:testIds) AND is_deleted = false
                """)
                .setParameter("status", status.name())
                .setParameter("testIds", testIds)
                .executeUpdate();
        entityManager.clear();
        return updated;
    }

    /**
     * Bulk-updates category and/or CEFR level for the specified non-deleted reading tests.
     *
     * @param testIds         target reading test IDs
     * @param updateCategory  whether to update category
     * @param category        normalized category value (may be {@code null} to clear)
     * @param updateCefrLevel whether to update CEFR level
     * @param cefrLevel       normalized CEFR level value (may be {@code null} to clear)
     * @return number of affected rows
     */
    public int bulkUpdateMetadata(
            List<UUID> testIds,
            boolean updateCategory,
            String category,
            boolean updateCefrLevel,
            String cefrLevel) {
        List<String> assignments = new ArrayList<>();
        if (updateCategory) {
            assignments.add(category == null ? "category = NULL" : "category = :category");
        }
        if (updateCefrLevel) {
            assignments.add(cefrLevel == null ? "cefr_level = NULL" : "cefr_level = :cefrLevel");
        }
        if (assignments.isEmpty()) {
            return 0;
        }
        assignments.add("updated_at = CURRENT_TIMESTAMP");

        entityManager.flush();
        Query query = entityManager.createNativeQuery(
                "UPDATE reading_tests SET " + String.join(", ", assignments)
                        + " WHERE id IN (:testIds) AND is_deleted = false");
        if (updateCategory && category != null) {
            query.setParameter("category", category);
        }
        if (updateCefrLevel && cefrLevel != null) {
            query.setParameter("cefrLevel", cefrLevel);
        }
        query.setParameter("testIds", testIds);
        int updated = query.executeUpdate();
        entityManager.clear();
        return updated;
    }

    /**
     * Soft-deletes all non-deleted reading sessions belonging to the specified test IDs.
     *
     * @param testIds target reading test IDs
     * @return number of soft-deleted session rows
     */
    public int softDeleteSessionsByTestIds(List<UUID> testIds) {
        entityManager.flush();
        int updated = entityManager.createNativeQuery("""
                UPDATE reading_sessions
                SET is_deleted = true, updated_at = CURRENT_TIMESTAMP
                WHERE test_id IN (:testIds) AND is_deleted = false
                """)
                .setParameter("testIds", testIds)
                .executeUpdate();
        entityManager.clear();
        return updated;
    }

    /**
     * Soft-deletes all non-deleted reading tests with the specified IDs.
     *
     * @param testIds target reading test IDs
     * @return number of soft-deleted test rows
     */
    public int softDeleteTestsByIds(List<UUID> testIds) {
        entityManager.flush();
        int updated = entityManager.createNativeQuery("""
                UPDATE reading_tests
                SET is_deleted = true, updated_at = CURRENT_TIMESTAMP
                WHERE id IN (:testIds) AND is_deleted = false
                """)
                .setParameter("testIds", testIds)
                .executeUpdate();
        entityManager.clear();
        return updated;
    }

    /**
     * Permanently deletes a reading session row by ID.
     *
     * @param sessionId reading session ID
     * @return number of deleted rows (0 if not found, 1 if deleted)
     */
    public int hardDeleteSessionById(UUID sessionId) {
        entityManager.flush();
        int deleted = entityManager.createNativeQuery("DELETE FROM reading_sessions WHERE id = :sessionId")
                .setParameter("sessionId", sessionId)
                .executeUpdate();
        entityManager.clear();
        return deleted;
    }

    private String buildOrderByClause(String sortBy, String sortDir) {
        String direction = "asc".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";
        String column = switch (StringUtils.defaultString(sortBy).trim()) {
            case "updatedAt" -> "COALESCE(t.updated_at, t.created_at)";
            case "title" -> "LOWER(t.title)";
            case "totalQuestions" -> "t.total_questions";
            case "sessionCount" -> "COALESCE(sc.session_count, 0)";
            default -> "t.created_at";
        };
        return " ORDER BY " + column + " " + direction + ", t.id DESC ";
    }

    private AdminReadingTestSummaryDto mapTestSummaryRow(Object[] row) {
        return AdminReadingTestSummaryDto.builder()
                .id(toUuid(row[0]))
                .title(toStringOrNull(row[1]))
                .testType(toEnum(row[2], ReadingTestType.class))
                .visibility(toEnum(row[3], ReadingTestVisibility.class))
                .status(toEnum(row[4], ReadingTestStatus.class))
                .sourceType(toEnum(row[5], ReadingSourceType.class))
                .sourceFileName(toStringOrNull(row[6]))
                .passageCount(toInt(row[7]))
                .totalQuestions(toInt(row[8]))
                .recommendedTimeMinutes(toInt(row[9]))
                .answerSource(toEnum(row[10], ReadingAnswerSource.class))
                .questionTypeTags(parseTagsList(toStringOrNull(row[11])))
                .category(toStringOrNull(row[12]))
                .cefrLevel(toStringOrNull(row[13]))
                .ownerId(toUuid(row[14]))
                .ownerName(toStringOrNull(row[15]))
                .ownerEmail(toStringOrNull(row[16]))
                .sessionCount(toLong(row[17]))
                .inProgressSessionCount(toLong(row[18]))
                .submittedSessionCount(toLong(row[19]))
                .createdAt(toLocalDateTime(row[20]))
                .updatedAt(toLocalDateTime(row[21]))
                .build();
    }

    private AdminReadingSessionDto mapSessionRow(Object[] row) {
        return AdminReadingSessionDto.builder()
                .sessionId(toUuid(row[0]))
                .testId(toUuid(row[1]))
                .userId(toUuid(row[2]))
                .userName(toStringOrNull(row[3]))
                .userEmail(toStringOrNull(row[4]))
                .mode(toEnum(row[5], ReadingPracticeMode.class))
                .timerMode(toEnum(row[6], ReadingTimerMode.class))
                .selectedPassages(parseIntegerList(toStringOrNull(row[7])))
                .elapsedSeconds(toInt(row[8]))
                .timeLimitSeconds(toNullableInt(row[9]))
                .status(toEnum(row[10], ReadingSessionStatus.class))
                .answeredCount(countNonBlankAnswers(toStringOrNull(row[11])))
                .correctCount(toNullableInt(row[12]))
                .totalQuestions(toNullableInt(row[13]))
                .accuracyPercent(toNullableDouble(row[14]))
                .estimatedBand(toNullableDouble(row[15]))
                .createdAt(toLocalDateTime(row[16]))
                .updatedAt(toLocalDateTime(row[17]))
                .submittedAt(toLocalDateTime(row[18]))
                .build();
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

    private List<Integer> parseIntegerList(String json) {
        if (StringUtils.isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            List<Integer> parsed = objectMapper.readValue(json, new TypeReference<>() {});
            return parsed != null ? parsed : new ArrayList<>();
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize selected passages JSON: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private int countNonBlankAnswers(String json) {
        if (StringUtils.isBlank(json)) {
            return 0;
        }
        try {
            Map<String, String> answers = objectMapper.readValue(json, new TypeReference<>() {});
            if (answers == null || answers.isEmpty()) {
                return 0;
            }
            return (int) answers.values().stream()
                    .filter(StringUtils::isNotBlank)
                    .count();
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize user answers JSON: {}", e.getMessage());
            return 0;
        }
    }

    private static UUID toUuid(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID uuid) {
            return uuid;
        }
        return UUID.fromString(value.toString());
    }

    private static String toStringOrNull(Object value) {
        return value != null ? value.toString() : null;
    }

    private static <E extends Enum<E>> E toEnum(Object value, Class<E> enumType) {
        if (value == null) {
            return null;
        }
        if (enumType.isInstance(value)) {
            return enumType.cast(value);
        }
        return Enum.valueOf(enumType, value.toString());
    }

    private static long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }

    private static int toInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        return Integer.parseInt(value.toString());
    }

    private static Integer toNullableInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        return Integer.valueOf(value.toString());
    }

    private static Double toNullableDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return Double.valueOf(value.toString());
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toLocalDateTime();
        }
        if (value instanceof Instant instant) {
            return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
        }
        return LocalDateTime.parse(value.toString());
    }
}
