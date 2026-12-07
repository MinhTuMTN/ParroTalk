package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.IeltsWritingTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface IeltsWritingTestRepository extends JpaRepository<IeltsWritingTest, UUID> {

    Optional<IeltsWritingTest> findByIdAndUserId(UUID id, UUID userId);

    Page<IeltsWritingTest> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
