package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.VocabularyList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link VocabularyList} entities.
 *
 * @author MinhTuMTN
 */
@Repository
public interface VocabularyListRepository extends JpaRepository<VocabularyList, UUID> {

    /**
     * Finds all vocabulary lists owned by a user, ordered newest first.
     *
     * @param ownerId owner user UUID
     * @return ordered list of owned vocabulary lists
     */
    List<VocabularyList> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    /**
     * Finds a vocabulary list by its unique share token.
     *
     * @param shareToken share token string
     * @return optional matching vocabulary list
     */
    Optional<VocabularyList> findByShareToken(String shareToken);

    /**
     * Checks whether a vocabulary list exists and belongs to the given owner.
     *
     * @param id      vocabulary list UUID
     * @param ownerId owner user UUID
     * @return {@code true} if owned by the user
     */
    boolean existsByIdAndOwnerId(UUID id, UUID ownerId);
}
