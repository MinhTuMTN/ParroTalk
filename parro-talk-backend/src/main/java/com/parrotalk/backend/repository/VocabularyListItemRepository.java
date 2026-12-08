package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.VocabularyListItem;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link VocabularyListItem} entities.
 *
 * @author MinhTuMTN
 */
@Repository
public interface VocabularyListItemRepository extends JpaRepository<VocabularyListItem, UUID> {

    /**
     * Lists all items in a vocabulary list ordered by display order and creation time.
     *
     * @param listId vocabulary list UUID
     * @return ordered list items
     */
    List<VocabularyListItem> findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(UUID listId);

    /**
     * Batch-loads items belonging to any of the specified vocabulary lists.
     *
     * @param listIds collection of vocabulary list UUIDs
     * @return matching list items
     */
    List<VocabularyListItem> findByVocabularyListIdIn(Collection<UUID> listIds);

    /**
     * Finds a single item in a vocabulary list by its normalized word.
     *
     * @param listId         vocabulary list UUID
     * @param normalizedWord lowercased trimmed word
     * @return optional matching item
     */
    Optional<VocabularyListItem> findByVocabularyListIdAndNormalizedWord(UUID listId, String normalizedWord);

    /**
     * Batch-loads existing items in a vocabulary list matching any of the given normalized words.
     *
     * @param listId          vocabulary list UUID
     * @param normalizedWords collection of normalized words
     * @return matching list items
     */
    List<VocabularyListItem> findByVocabularyListIdAndNormalizedWordIn(
            UUID listId,
            Collection<String> normalizedWords);

    /**
     * Counts items grouped by vocabulary list ID in a single aggregate query to prevent N+1 lazy loading.
     *
     * @param listIds collection of vocabulary list UUIDs
     * @return rows of {@code [listId (UUID), itemCount (Long)]}
     */
    @Query("""
            SELECT i.vocabularyList.id, COUNT(i)
            FROM VocabularyListItem i
            WHERE i.vocabularyList.id IN :listIds
            GROUP BY i.vocabularyList.id
            """)
    List<Object[]> countGroupedByVocabularyListIdIn(@Param("listIds") Collection<UUID> listIds);

    /**
     * Finds all list items owned by the given user referencing the specified vocabulary.
     *
     * @param ownerId      owner user UUID
     * @param vocabularyId vocabulary UUID
     * @return matching items ordered by list creation timestamp descending
     */
    @Query("""
            SELECT i FROM VocabularyListItem i
            JOIN FETCH i.vocabularyList l
            WHERE l.owner.id = :ownerId AND i.vocabulary.id = :vocabularyId
            ORDER BY l.createdAt DESC
            """)
    List<VocabularyListItem> findByListOwnerIdAndVocabularyId(
            @Param("ownerId") UUID ownerId,
            @Param("vocabularyId") UUID vocabularyId);
}
