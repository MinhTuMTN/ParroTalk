package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingCategoryCountDto;
import com.parrotalk.backend.entity.ReadingTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ReadingTest} entities.
 *
 * @author MinhTuMTN
 */
public interface ReadingTestRepository
        extends JpaRepository<ReadingTest, UUID>, JpaSpecificationExecutor<ReadingTest>, ReadingTestRepositoryCustom {

    /**
     * Finds paginated reading tests owned by a user.
     *
     * @param ownerId  owner user ID
     * @param pageable pagination and sorting parameters
     * @return page of reading tests
     */
    Page<ReadingTest> findByOwnerId(UUID ownerId, Pageable pageable);

    /**
     * Counts active reading tests created by an owner after a given timestamp.
     *
     * @param ownerId owner user ID
     * @param after   cutoff timestamp
     * @return number of matching tests
     */
    long countByOwnerIdAndCreatedAtAfter(UUID ownerId, LocalDateTime after);

    /**
     * Counts all reading tests (including soft-deleted) uploaded by an owner since a given timestamp.
     *
     * @param ownerId owner user ID
     * @param after   cutoff timestamp
     * @return total upload count since the cutoff
     */
    @Query(value = "SELECT COUNT(*) FROM reading_tests WHERE owner_id = :ownerId AND created_at > :after", nativeQuery = true)
    long countUploadsByOwnerSince(@Param("ownerId") UUID ownerId, @Param("after") LocalDateTime after);

    /**
     * Soft-deletes a reading test by its ID.
     *
     * @param testId ID of the test to soft-delete
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE reading_tests SET is_deleted = true WHERE id = :testId", nativeQuery = true)
    void softDeleteById(@Param("testId") UUID testId);

    /**
     * Lists distinct non-blank categories of all public ready reading tests with counts.
     *
     * @return category counts ordered by test count descending, then category ascending
     */
    @Query("""
            SELECT new com.parrotalk.backend.dto.reading.ReadingCategoryCountDto(
                t.category, COUNT(t)
            )
            FROM ReadingTest t
            WHERE t.visibility = com.parrotalk.backend.constant.reading.ReadingTestVisibility.PUBLIC
              AND t.status = com.parrotalk.backend.constant.reading.ReadingTestStatus.READY
              AND t.category IS NOT NULL
              AND TRIM(t.category) <> ''
            GROUP BY t.category
            ORDER BY COUNT(t) DESC, t.category ASC
            """)
    List<ReadingCategoryCountDto> findAllPublicCategoryCounts();

    /**
     * Lists distinct non-blank categories of public ready reading tests with counts
     * for a specific IELTS module type.
     *
     * @param testType IELTS module filter (must not be null)
     * @return category counts ordered by test count descending, then category ascending
     */
    @Query("""
            SELECT new com.parrotalk.backend.dto.reading.ReadingCategoryCountDto(
                t.category, COUNT(t)
            )
            FROM ReadingTest t
            WHERE t.visibility = com.parrotalk.backend.constant.reading.ReadingTestVisibility.PUBLIC
              AND t.status = com.parrotalk.backend.constant.reading.ReadingTestStatus.READY
              AND t.category IS NOT NULL
              AND TRIM(t.category) <> ''
              AND t.testType = :testType
            GROUP BY t.category
            ORDER BY COUNT(t) DESC, t.category ASC
            """)
    List<ReadingCategoryCountDto> findPublicCategoryCountsByTestType(@Param("testType") ReadingTestType testType);
}
