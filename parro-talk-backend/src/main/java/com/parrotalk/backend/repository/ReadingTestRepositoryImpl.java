package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.dto.reading.ReadingTestListRequestDto;
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.util.LikePatternUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Criteria-based DTO projection implementation for {@link ReadingTestRepositoryCustom}.
 * Selects only lightweight metadata columns and skips heavy JSON columns.
 *
 * @author MinhTuMTN
 */
@Repository
public class ReadingTestRepositoryImpl implements ReadingTestRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<ReadingTestSummaryDto> findPublicSummaries(ReadingTestListRequestDto request, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Tuple> dataQuery = cb.createTupleQuery();
        Root<ReadingTest> root = dataQuery.from(ReadingTest.class);
        List<Predicate> dataPredicates = buildPublicPredicates(cb, root, request);
        selectSummaryColumns(dataQuery, root);
        dataQuery.where(dataPredicates.toArray(new Predicate[0]));
        dataQuery.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));

        TypedQuery<Tuple> typedDataQuery = entityManager.createQuery(dataQuery);
        typedDataQuery.setFirstResult((int) pageable.getOffset());
        typedDataQuery.setMaxResults(pageable.getPageSize());

        List<ReadingTestSummaryDto> content = typedDataQuery.getResultList().stream()
                .map(this::toSummaryDto)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
            Root<ReadingTest> countRoot = countQuery.from(ReadingTest.class);
            List<Predicate> countPredicates = buildPublicPredicates(cb, countRoot, request);
            countQuery.select(cb.count(countRoot));
            countQuery.where(countPredicates.toArray(new Predicate[0]));
            total = entityManager.createQuery(countQuery).getSingleResult();
        }

        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public Page<ReadingTestSummaryDto> findOwnerSummaries(UUID ownerId, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Tuple> dataQuery = cb.createTupleQuery();
        Root<ReadingTest> root = dataQuery.from(ReadingTest.class);
        selectSummaryColumns(dataQuery, root);
        dataQuery.where(cb.equal(root.get("owner").get("id"), ownerId));
        dataQuery.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));

        TypedQuery<Tuple> typedDataQuery = entityManager.createQuery(dataQuery);
        typedDataQuery.setFirstResult((int) pageable.getOffset());
        typedDataQuery.setMaxResults(pageable.getPageSize());

        List<ReadingTestSummaryDto> content = typedDataQuery.getResultList().stream()
                .map(this::toSummaryDto)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
            Root<ReadingTest> countRoot = countQuery.from(ReadingTest.class);
            countQuery.select(cb.count(countRoot));
            countQuery.where(cb.equal(countRoot.get("owner").get("id"), ownerId));
            total = entityManager.createQuery(countQuery).getSingleResult();
        }

        return new PageImpl<>(content, pageable, total);
    }

    private void selectSummaryColumns(CriteriaQuery<Tuple> query, Root<ReadingTest> root) {
        query.multiselect(
                root.get("id").alias("id"),
                root.get("title").alias("title"),
                root.get("testType").alias("testType"),
                root.get("visibility").alias("visibility"),
                root.get("status").alias("status"),
                root.get("sourceType").alias("sourceType"),
                root.get("sourceFileName").alias("sourceFileName"),
                root.get("passageCount").alias("passageCount"),
                root.get("totalQuestions").alias("totalQuestions"),
                root.get("recommendedTimeMinutes").alias("recommendedTimeMinutes"),
                root.get("answerSource").alias("answerSource"),
                root.get("questionTypeTags").alias("questionTypeTags"),
                root.get("category").alias("category"),
                root.get("cefrLevel").alias("cefrLevel"),
                root.get("createdAt").alias("createdAt")
        );
    }

    private List<Predicate> buildPublicPredicates(
            CriteriaBuilder cb,
            Root<ReadingTest> root,
            ReadingTestListRequestDto request) {
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.equal(root.get("visibility"), ReadingTestVisibility.PUBLIC));
        predicates.add(cb.equal(root.get("status"), ReadingTestStatus.READY));

        if (request.getTestType() != null) {
            predicates.add(cb.equal(root.get("testType"), request.getTestType()));
        }
        if (StringUtils.isNotBlank(request.getCategory())) {
            predicates.add(cb.equal(root.get("category"), request.getCategory().trim()));
        }
        if (StringUtils.isNotBlank(request.getCefrLevel())) {
            predicates.add(cb.equal(
                    cb.upper(root.get("cefrLevel")),
                    request.getCefrLevel().trim().toUpperCase(Locale.ROOT)));
        }
        if (request.getPassageCount() != null && request.getPassageCount() > 0) {
            if (request.getPassageCount() >= 3) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("passageCount"), 3));
            } else {
                predicates.add(cb.equal(root.get("passageCount"), request.getPassageCount()));
            }
        }
        if (StringUtils.isNotBlank(request.getQuestionType())) {
            predicates.add(cb.like(
                    cb.upper(root.get("questionTypeTags")),
                    LikePatternUtils.containsUpperCase(request.getQuestionType()),
                    LikePatternUtils.DEFAULT_ESCAPE_CHAR));
        }
        if (StringUtils.isNotBlank(request.getSearch())) {
            String pattern = LikePatternUtils.containsIgnoreCase(request.getSearch());
            predicates.add(cb.like(cb.lower(root.get("title")), pattern, LikePatternUtils.DEFAULT_ESCAPE_CHAR));
        }
        return predicates;
    }

    private ReadingTestSummaryDto toSummaryDto(Tuple tuple) {
        return ReadingTestSummaryDto.builder()
                .id(tuple.get("id", UUID.class))
                .title(tuple.get("title", String.class))
                .testType(tuple.get("testType", ReadingTestType.class))
                .visibility(tuple.get("visibility", ReadingTestVisibility.class))
                .status(tuple.get("status", ReadingTestStatus.class))
                .sourceType(tuple.get("sourceType", ReadingSourceType.class))
                .sourceFileName(tuple.get("sourceFileName", String.class))
                .passageCount(tuple.get("passageCount", Integer.class))
                .totalQuestions(tuple.get("totalQuestions", Integer.class))
                .recommendedTimeMinutes(tuple.get("recommendedTimeMinutes", Integer.class))
                .answerSource(tuple.get("answerSource", ReadingAnswerSource.class))
                .questionTypeTags(parseTagsList(tuple.get("questionTypeTags", String.class)))
                .category(tuple.get("category", String.class))
                .cefrLevel(tuple.get("cefrLevel", String.class))
                .createdAt(tuple.get("createdAt", LocalDateTime.class))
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
}
