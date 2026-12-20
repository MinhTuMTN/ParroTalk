package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.listening.ListeningTestListRequestDto;
import com.parrotalk.backend.dto.listening.ListeningTestSummaryDto;
import com.parrotalk.backend.entity.ListeningTest;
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
 * Criteria-based DTO projection implementation for {@link ListeningTestRepositoryCustom}.
 * Selects lightweight metadata columns and skips heavy JSON blobs.
 *
 * @author MinhTuMTN
 */
@Repository
public class ListeningTestRepositoryImpl implements ListeningTestRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<ListeningTestSummaryDto> findPublicSummaries(ListeningTestListRequestDto request, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Tuple> dataQuery = cb.createTupleQuery();
        Root<ListeningTest> root = dataQuery.from(ListeningTest.class);
        List<Predicate> predicates = buildPublicPredicates(cb, root, request);
        selectSummaryColumns(dataQuery, root);
        dataQuery.where(predicates.toArray(new Predicate[0]));
        dataQuery.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));

        TypedQuery<Tuple> typedDataQuery = entityManager.createQuery(dataQuery);
        typedDataQuery.setFirstResult((int) pageable.getOffset());
        typedDataQuery.setMaxResults(pageable.getPageSize());

        List<ListeningTestSummaryDto> content = typedDataQuery.getResultList().stream()
                .map(this::toSummaryDto)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
            Root<ListeningTest> countRoot = countQuery.from(ListeningTest.class);
            List<Predicate> countPredicates = buildPublicPredicates(cb, countRoot, request);
            countQuery.select(cb.count(countRoot));
            countQuery.where(countPredicates.toArray(new Predicate[0]));
            total = entityManager.createQuery(countQuery).getSingleResult();
        }

        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public Page<ListeningTestSummaryDto> findOwnerSummaries(UUID ownerId, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Tuple> dataQuery = cb.createTupleQuery();
        Root<ListeningTest> root = dataQuery.from(ListeningTest.class);
        selectSummaryColumns(dataQuery, root);
        dataQuery.where(cb.equal(root.get("owner").get("id"), ownerId));
        dataQuery.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));

        TypedQuery<Tuple> typedDataQuery = entityManager.createQuery(dataQuery);
        typedDataQuery.setFirstResult((int) pageable.getOffset());
        typedDataQuery.setMaxResults(pageable.getPageSize());

        List<ListeningTestSummaryDto> content = typedDataQuery.getResultList().stream()
                .map(this::toSummaryDto)
                .toList();

        long total;
        if (pageable.getOffset() == 0 && content.size() < pageable.getPageSize()) {
            total = content.size();
        } else {
            CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
            Root<ListeningTest> countRoot = countQuery.from(ListeningTest.class);
            countQuery.select(cb.count(countRoot));
            countQuery.where(cb.equal(countRoot.get("owner").get("id"), ownerId));
            total = entityManager.createQuery(countQuery).getSingleResult();
        }

        return new PageImpl<>(content, pageable, total);
    }

    private void selectSummaryColumns(CriteriaQuery<Tuple> query, Root<ListeningTest> root) {
        query.multiselect(
                root.get("id").alias("id"),
                root.get("title").alias("title"),
                root.get("visibility").alias("visibility"),
                root.get("status").alias("status"),
                root.get("sourceType").alias("sourceType"),
                root.get("sourceFileName").alias("sourceFileName"),
                root.get("audioMode").alias("audioMode"),
                root.get("audioDurationSeconds").alias("audioDurationSeconds"),
                root.get("partCount").alias("partCount"),
                root.get("totalQuestions").alias("totalQuestions"),
                root.get("recommendedTimeMinutes").alias("recommendedTimeMinutes"),
                root.get("answerSource").alias("answerSource"),
                root.get("transcriptStatus").alias("transcriptStatus"),
                root.get("questionTypeTags").alias("questionTypeTags"),
                root.get("category").alias("category"),
                root.get("cefrLevel").alias("cefrLevel"),
                root.get("createdAt").alias("createdAt"));
    }

    private List<Predicate> buildPublicPredicates(
            CriteriaBuilder cb,
            Root<ListeningTest> root,
            ListeningTestListRequestDto req) {
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.equal(root.get("visibility"), ListeningTestVisibility.PUBLIC));
        predicates.add(cb.equal(root.get("status"), ListeningTestStatus.READY));

        if (req == null) {
            return predicates;
        }
        if (StringUtils.isNotBlank(req.getCategory())) {
            predicates.add(cb.equal(root.get("category"), req.getCategory().trim()));
        }
        if (StringUtils.isNotBlank(req.getCefrLevel())) {
            predicates.add(cb.equal(cb.upper(root.get("cefrLevel")), req.getCefrLevel().trim().toUpperCase(Locale.ROOT)));
        }
        if (req.getPartCount() != null && req.getPartCount() > 0) {
            predicates.add(cb.equal(root.get("partCount"), req.getPartCount()));
        }
        if (StringUtils.isNotBlank(req.getQuestionType())) {
            String pattern = LikePatternUtils.containsUpperCase(req.getQuestionType());
            predicates.add(cb.like(cb.upper(root.get("questionTypeTags")), pattern, LikePatternUtils.DEFAULT_ESCAPE_CHAR));
        }
        if (StringUtils.isNotBlank(req.getSearch())) {
            String pattern = LikePatternUtils.containsIgnoreCase(req.getSearch());
            predicates.add(cb.like(cb.lower(root.get("title")), pattern, LikePatternUtils.DEFAULT_ESCAPE_CHAR));
        }
        return predicates;
    }

    private ListeningTestSummaryDto toSummaryDto(Tuple tuple) {
        String rawTags = tuple.get("questionTypeTags", String.class);
        List<String> tags = StringUtils.isBlank(rawTags)
                ? List.of()
                : Arrays.stream(rawTags.split(","))
                        .map(String::trim)
                        .filter(StringUtils::isNotBlank)
                        .toList();

        return ListeningTestSummaryDto.builder()
                .id(tuple.get("id", UUID.class))
                .title(tuple.get("title", String.class))
                .visibility(tuple.get("visibility", ListeningTestVisibility.class))
                .status(tuple.get("status", ListeningTestStatus.class))
                .sourceType(tuple.get("sourceType", ListeningSourceType.class))
                .sourceFileName(tuple.get("sourceFileName", String.class))
                .audioMode(tuple.get("audioMode", ListeningAudioMode.class))
                .audioDurationSeconds(tuple.get("audioDurationSeconds", Integer.class))
                .partCount(tuple.get("partCount", Integer.class))
                .totalQuestions(tuple.get("totalQuestions", Integer.class))
                .recommendedTimeMinutes(tuple.get("recommendedTimeMinutes", Integer.class))
                .answerSource(tuple.get("answerSource", ListeningAnswerSource.class))
                .transcriptStatus(tuple.get("transcriptStatus", ListeningTranscriptStatus.class))
                .questionTypeTags(tags)
                .category(tuple.get("category", String.class))
                .cefrLevel(tuple.get("cefrLevel", String.class))
                .createdAt(tuple.get("createdAt", LocalDateTime.class))
                .build();
    }
}
