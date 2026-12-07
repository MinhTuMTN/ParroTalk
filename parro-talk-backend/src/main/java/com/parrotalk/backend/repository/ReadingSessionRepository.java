package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.entity.ReadingSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReadingSessionRepository extends JpaRepository<ReadingSession, UUID> {

    @EntityGraph(attributePaths = {"test"})
    Page<ReadingSession> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"test"})
    List<ReadingSession> findTop5ByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, ReadingSessionStatus status);

    @EntityGraph(attributePaths = {"test", "user", "test.owner"})
    Optional<ReadingSession> findWithTestById(UUID id);

    boolean existsByTestIdAndUserIdAndStatus(UUID testId, UUID userId, ReadingSessionStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE reading_sessions SET is_deleted = true WHERE test_id = :testId", nativeQuery = true)
    void softDeleteByTestId(@Param("testId") UUID testId);
}
