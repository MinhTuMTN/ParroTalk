package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.entity.UserLessonHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserLessonHistoryRepository extends JpaRepository<UserLessonHistory, UUID> {

    List<UserLessonHistory> findByUserId(UUID userId);

    long countByUserId(UUID userId);

    @Query("""
            SELECT h FROM UserLessonHistory h
            JOIN FETCH h.lesson l
            WHERE h.user.id = :userId
              AND l.isDeleted = false
              AND (:mode IS NULL OR h.dictationMode = :mode)
            ORDER BY h.createdAt DESC
            """)
    List<UserLessonHistory> findAllByUserIdWithLesson(
            @Param("userId") UUID userId,
            @Param("mode") DictationMode mode);

    @Query("""
            SELECT h FROM UserLessonHistory h
            JOIN FETCH h.lesson l
            WHERE h.user.id = :userId
              AND l.id = :lessonId
              AND l.isDeleted = false
            ORDER BY h.createdAt DESC
            """)
    List<UserLessonHistory> findAllByUserIdAndLessonIdWithLesson(
            @Param("userId") UUID userId,
            @Param("lessonId") UUID lessonId);

    Optional<UserLessonHistory> findByHistoryIdAndUser_Id(UUID historyId, UUID userId);
}
