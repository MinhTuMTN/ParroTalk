package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface IeltsWritingPromptRepository extends JpaRepository<IeltsWritingPrompt, UUID> {

    Optional<IeltsWritingPrompt> findBySlug(String slug);

    @Query("""
            SELECT p FROM IeltsWritingPrompt p
            WHERE (
                (p.source = com.parrotalk.backend.constant.ielts.IeltsPromptSource.CURATED AND p.isPublished = true)
                OR (p.source = com.parrotalk.backend.constant.ielts.IeltsPromptSource.USER_CUSTOM AND p.createdByUser.id = :userId)
            )
            AND (:source IS NULL OR p.source = :source)
            AND (:module IS NULL OR p.module = :module OR p.taskType = com.parrotalk.backend.constant.ielts.IeltsTaskType.TASK_2)
            AND (:taskType IS NULL OR p.taskType = :taskType)
            AND (:questionType IS NULL OR p.questionType = :questionType)
            AND (:searchPattern = '' OR LOWER(p.title) LIKE :searchPattern
                 OR LOWER(p.topic) LIKE :searchPattern
                 OR LOWER(p.promptText) LIKE :searchPattern)
            ORDER BY p.source ASC, p.createdAt DESC
            """)
    Page<IeltsWritingPrompt> findVisiblePrompts(
            @Param("userId") UUID userId,
            @Param("source") IeltsPromptSource source,
            @Param("module") IeltsModule module,
            @Param("taskType") IeltsTaskType taskType,
            @Param("questionType") IeltsQuestionType questionType,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);

    @Query("""
            SELECT p FROM IeltsWritingPrompt p
            WHERE (:module IS NULL OR p.module = :module)
            AND (:taskType IS NULL OR p.taskType = :taskType)
            AND (:questionType IS NULL OR p.questionType = :questionType)
            AND (:published IS NULL OR p.isPublished = :published)
            AND (:searchPattern = '' OR LOWER(p.title) LIKE :searchPattern
                 OR LOWER(p.topic) LIKE :searchPattern
                 OR LOWER(p.promptText) LIKE :searchPattern)
            ORDER BY p.createdAt DESC
            """)
    Page<IeltsWritingPrompt> findAdminPrompts(
            @Param("module") IeltsModule module,
            @Param("taskType") IeltsTaskType taskType,
            @Param("questionType") IeltsQuestionType questionType,
            @Param("published") Boolean published,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);
}
