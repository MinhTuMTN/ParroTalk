package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.Vocabulary;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Vocabulary} entities.
 *
 * @author MinhTuMTN
 */
@Repository
public interface VocabularyRepository
        extends JpaRepository<Vocabulary, UUID>, JpaSpecificationExecutor<Vocabulary>, VocabularyRepositoryCustom {

    /**
     * Finds a vocabulary entry by its exact normalized word.
     *
     * @param normalizedWord lowercased trimmed word
     * @return optional matching vocabulary
     */
    Optional<Vocabulary> findByNormalizedWord(String normalizedWord);

    /**
     * Batch-loads vocabularies matching any normalized word in the provided list.
     *
     * @param normalizedWords list of normalized words
     * @return matching vocabularies
     */
    List<Vocabulary> findByNormalizedWordIn(List<String> normalizedWords);

    /**
     * Finds a page of vocabularies whose normalized word starts with the given prefix.
     *
     * @param prefix   normalized prefix
     * @param pageable pagination specification
     * @return page of matching vocabularies
     */
    Page<Vocabulary> findByNormalizedWordStartingWith(String prefix, Pageable pageable);

    /**
     * Finds top 5 prefix suggestions ordered alphabetically.
     *
     * @param prefix normalized prefix
     * @return up to 5 matching vocabularies
     */
    List<Vocabulary> findTop5ByNormalizedWordStartingWithOrderByNormalizedWordAsc(String prefix);

    /**
     * Finds top 5 substring suggestions ordered alphabetically.
     *
     * @param fragment normalized substring fragment
     * @return up to 5 matching vocabularies
     */
    List<Vocabulary> findTop5ByNormalizedWordContainingOrderByNormalizedWordAsc(String fragment);

    /**
     * Loads vocabularies with senses in one query; pronunciations are batch-loaded via {@code @BatchSize}.
     *
     * @param normalizedWords collection of normalized words
     * @return vocabularies with eagerly fetched senses
     */
    @EntityGraph(attributePaths = {"senses"})
    @Query("SELECT v FROM Vocabulary v WHERE v.normalizedWord IN :normalizedWords")
    List<Vocabulary> findByNormalizedWordInWithSenses(@Param("normalizedWords") Collection<String> normalizedWords);

    /**
     * Selects up to {@code limit} random vocabulary words.
     *
     * @param limit maximum number of words to return
     * @return list of random words
     */
    @Query(value = "SELECT word FROM vocabularies ORDER BY RANDOM() LIMIT :limit", nativeQuery = true)
    List<String> findRandomWords(@Param("limit") int limit);

    /**
     * Loads a single vocabulary with its senses graph by ID.
     *
     * @param id vocabulary UUID
     * @return optional vocabulary with senses
     */
    @EntityGraph(attributePaths = {"senses"})
    @Query("SELECT v FROM Vocabulary v WHERE v.id = :id")
    Optional<Vocabulary> findByIdWithGraph(@Param("id") UUID id);

    /**
     * Page of distinct vocabulary IDs that have at least one live sense in the given topic,
     * ordered deterministically by normalized word and ID so pages never overlap or skip rows.
     *
     * @param topicId  topic UUID
     * @param pageable pagination specification
     * @return page of matching vocabulary IDs
     */
    @Query(value = """
            SELECT v.id FROM Vocabulary v
            WHERE EXISTS (SELECT 1 FROM VocabularySense s WHERE s.vocabulary = v AND s.topic.id = :topicId)
            ORDER BY v.normalizedWord ASC, v.id ASC
            """,
            countQuery = """
            SELECT COUNT(v) FROM Vocabulary v
            WHERE EXISTS (SELECT 1 FROM VocabularySense s WHERE s.vocabulary = v AND s.topic.id = :topicId)
            """)
    Page<UUID> findIdsByTopicId(@Param("topicId") UUID topicId, Pageable pageable);

    /**
     * Loads vocabularies with senses in one query by ID; pronunciations are batch-loaded via {@code @BatchSize}.
     *
     * @param ids collection of vocabulary UUIDs
     * @return vocabularies with eagerly fetched senses
     */
    @EntityGraph(attributePaths = {"senses"})
    @Query("SELECT v FROM Vocabulary v WHERE v.id IN :ids")
    List<Vocabulary> findAllByIdWithSenses(@Param("ids") Collection<UUID> ids);
}
