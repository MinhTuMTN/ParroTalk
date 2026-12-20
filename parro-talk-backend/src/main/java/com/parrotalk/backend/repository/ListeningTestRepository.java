package com.parrotalk.backend.repository;

import com.parrotalk.backend.dto.listening.ListeningCategoryCountDto;
import com.parrotalk.backend.entity.ListeningTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ListeningTestRepository
        extends JpaRepository<ListeningTest, UUID>, JpaSpecificationExecutor<ListeningTest>, ListeningTestRepositoryCustom {

    Page<ListeningTest> findByOwnerId(UUID ownerId, Pageable pageable);

    Optional<ListeningTest> findBySeedSlug(String seedSlug);

    boolean existsBySeedSlug(String seedSlug);

    @Query(value = "SELECT COUNT(*) FROM listening_tests WHERE owner_id = :ownerId AND created_at > :after", nativeQuery = true)
    long countUploadsByOwnerSince(@Param("ownerId") UUID ownerId, @Param("after") LocalDateTime after);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE listening_tests SET is_deleted = true WHERE id = :testId", nativeQuery = true)
    void softDeleteById(@Param("testId") UUID testId);

    @Query("""
            SELECT new com.parrotalk.backend.dto.listening.ListeningCategoryCountDto(
                t.category, COUNT(t)
            )
            FROM ListeningTest t
            WHERE t.visibility = com.parrotalk.backend.constant.listening.ListeningTestVisibility.PUBLIC
              AND t.status = com.parrotalk.backend.constant.listening.ListeningTestStatus.READY
              AND t.category IS NOT NULL
              AND TRIM(t.category) <> ''
            GROUP BY t.category
            ORDER BY COUNT(t) DESC, t.category ASC
            """)
    List<ListeningCategoryCountDto> findAllPublicCategoryCounts();
}
