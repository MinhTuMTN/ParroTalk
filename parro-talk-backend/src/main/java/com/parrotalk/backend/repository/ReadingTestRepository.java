package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.ReadingTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReadingTestRepository extends JpaRepository<ReadingTest, UUID>, JpaSpecificationExecutor<ReadingTest> {

    Optional<ReadingTest> findBySeedSlug(String seedSlug);

    Page<ReadingTest> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);

    long countByOwnerIdAndCreatedAtAfter(UUID ownerId, LocalDateTime after);

    @Query(value = "SELECT COUNT(*) FROM reading_tests WHERE owner_id = :ownerId AND created_at > :after", nativeQuery = true)
    long countUploadsByOwnerSince(@Param("ownerId") UUID ownerId, @Param("after") LocalDateTime after);

    @Query(value = "SELECT COUNT(*) FROM reading_tests WHERE seed_slug = :seedSlug", nativeQuery = true)
    long countBySeedSlugIncludingDeleted(@Param("seedSlug") String seedSlug);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE reading_tests SET is_deleted = true WHERE id = :testId", nativeQuery = true)
    void softDeleteById(@Param("testId") UUID testId);
}
