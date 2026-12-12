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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ReadingSession} entities.
 *
 * @author MinhTuMTN
 */
public interface ReadingSessionRepository extends JpaRepository<ReadingSession, UUID> {

    /**
     * Finds paginated reading sessions belonging to a user, ordered newest first.
     *
     * @param userId   user ID
     * @param pageable pagination parameters
     * @return page of reading sessions with their associated tests loaded
     */
    @EntityGraph(attributePaths = {"test"})
    Page<ReadingSession> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    /**
     * Finds up to five most recently updated reading sessions for a user with the given status.
     *
     * @param userId user ID
     * @param status session status filter
     * @return list of matching reading sessions
     */
    @EntityGraph(attributePaths = {"test"})
    List<ReadingSession> findTop5ByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, ReadingSessionStatus status);

    /**
     * Finds a reading session by ID with its test, user, and test owner eagerly fetched.
     *
     * @param id session ID
     * @return optional reading session
     */
    @EntityGraph(attributePaths = {"test", "user", "test.owner"})
    Optional<ReadingSession> findWithTestById(UUID id);

    /**
     * Checks whether a session exists for the given test, user, and status.
     *
     * @param testId test ID
     * @param userId user ID
     * @param status session status
     * @return {@code true} if a matching session exists
     */
    boolean existsByTestIdAndUserIdAndStatus(UUID testId, UUID userId, ReadingSessionStatus status);

    /**
     * Soft-deletes all reading sessions associated with the specified test ID.
     *
     * @param testId test ID whose sessions should be marked deleted
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE reading_sessions SET is_deleted = true WHERE test_id = :testId", nativeQuery = true)
    void softDeleteByTestId(@Param("testId") UUID testId);
}
