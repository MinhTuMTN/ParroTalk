package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.entity.UserLessonHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserLessonHistoryRepository extends JpaRepository<UserLessonHistory, UUID> {

    List<UserLessonHistory> findByUserId(UUID userId);

    long countByUserId(UUID userId);

    Optional<UserLessonHistory> findTopByUserIdAndLessonIdOrderByCreatedAtDesc(UUID userId, UUID lessonId);

    Optional<UserLessonHistory> findTopByUserIdAndLessonIdAndDictationModeOrderByCreatedAtDesc(
            UUID userId,
            UUID lessonId,
            DictationMode dictationMode);
}
