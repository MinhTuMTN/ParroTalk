package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.LessonStudyNote;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link LessonStudyNote}.
 */
@Repository
public interface LessonStudyNoteRepository extends JpaRepository<LessonStudyNote, UUID> {

    Optional<LessonStudyNote> findByLessonIdAndTargetLanguage(UUID lessonId, String targetLanguage);

    List<LessonStudyNote> findByLessonId(UUID lessonId);

    @Modifying
    @Query("""
            UPDATE LessonStudyNote n
            SET n.status = com.parrotalk.backend.constant.LessonStudyNoteStatus.STALE,
                n.updatedAt = CURRENT_TIMESTAMP
            WHERE n.lesson.id = :lessonId
              AND n.status = com.parrotalk.backend.constant.LessonStudyNoteStatus.READY
              AND n.isDeleted = false
            """)
    int markReadyNotesStaleByLessonId(@Param("lessonId") UUID lessonId);
}
