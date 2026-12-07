package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.entity.IeltsWritingSubmission;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IeltsWritingSubmissionRepository extends JpaRepository<IeltsWritingSubmission, UUID> {

    @EntityGraph(attributePaths = {"prompt", "test"})
    Optional<IeltsWritingSubmission> findByIdAndUserId(UUID id, UUID userId);

    @EntityGraph(attributePaths = {"prompt"})
    List<IeltsWritingSubmission> findByTestIdOrderByCreatedAtAsc(UUID testId);

    @EntityGraph(attributePaths = {"prompt", "test"})
    @Query("""
            SELECT s FROM IeltsWritingSubmission s
            WHERE s.user.id = :userId
            AND (:module IS NULL OR s.prompt.module = :module)
            AND (:taskType IS NULL OR s.prompt.taskType = :taskType)
            AND (:status IS NULL OR s.status = :status)
            ORDER BY s.createdAt DESC
            """)
    Page<IeltsWritingSubmission> findUserSubmissions(
            @Param("userId") UUID userId,
            @Param("module") IeltsModule module,
            @Param("taskType") IeltsTaskType taskType,
            @Param("status") IeltsSubmissionStatus status,
            Pageable pageable);

    Optional<IeltsWritingSubmission> findFirstByUserIdAndPromptIdAndContentHashAndStatusOrderByGradedAtDesc(
            UUID userId,
            UUID promptId,
            String contentHash,
            IeltsSubmissionStatus status);

    long countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(UUID userId, LocalDateTime dayStart);

    @EntityGraph(attributePaths = {"prompt"})
    List<IeltsWritingSubmission> findByUserIdAndStatusOrderByGradedAtAsc(UUID userId, IeltsSubmissionStatus status);

    List<IeltsWritingSubmission> findByParentSubmissionIdOrderByRevisionNumberAsc(UUID parentSubmissionId);

    List<IeltsWritingSubmission> findByUserIdAndPromptIdOrderByCreatedAtAsc(UUID userId, UUID promptId);
}
