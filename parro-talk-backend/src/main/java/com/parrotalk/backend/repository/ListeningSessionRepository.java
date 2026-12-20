package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.listening.ListeningSessionStatus;
import com.parrotalk.backend.entity.ListeningSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ListeningSessionRepository extends JpaRepository<ListeningSession, UUID> {

    @EntityGraph(attributePaths = {"test"})
    Page<ListeningSession> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"test"})
    List<ListeningSession> findTop5ByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, ListeningSessionStatus status);

    @EntityGraph(attributePaths = {"test", "user", "test.owner"})
    Optional<ListeningSession> findWithTestById(UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE listening_sessions SET is_deleted = true WHERE test_id = :testId", nativeQuery = true)
    void softDeleteByTestId(@Param("testId") UUID testId);
}
