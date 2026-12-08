package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.UserVocabularyListProgress;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserVocabularyListProgressRepository extends JpaRepository<UserVocabularyListProgress, UUID> {

    List<UserVocabularyListProgress> findByUserIdAndVocabularyListId(UUID userId, UUID listId);

    List<UserVocabularyListProgress> findByUserIdAndVocabularyListIdIn(UUID userId, Collection<UUID> listIds);

    Optional<UserVocabularyListProgress> findByUserIdAndListItemId(UUID userId, UUID listItemId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
            value = "UPDATE user_vocabulary_list_progress SET is_deleted = false WHERE user_id = :userId AND list_item_id = :listItemId AND is_deleted = true",
            nativeQuery = true)
    int reviveSoftDeletedByUserIdAndListItemId(
            @org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("listItemId") UUID listItemId);
}

