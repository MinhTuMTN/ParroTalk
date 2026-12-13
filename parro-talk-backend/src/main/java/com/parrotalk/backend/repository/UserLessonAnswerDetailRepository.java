package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.UserLessonAnswerDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface UserLessonAnswerDetailRepository extends JpaRepository<UserLessonAnswerDetail, UUID> {
    List<UserLessonAnswerDetail> findByHistory_HistoryId(UUID historyId);

    @Query("""
            SELECT d FROM UserLessonAnswerDetail d
            JOIN FETCH d.segment s
            WHERE d.history.historyId = :historyId
            ORDER BY s.displayOrder ASC
            """)
    List<UserLessonAnswerDetail> findByHistoryIdWithSegmentOrderByDisplayOrderAsc(@Param("historyId") UUID historyId);
}
