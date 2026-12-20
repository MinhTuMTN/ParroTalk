package com.parrotalk.backend.repository;

import com.parrotalk.backend.dto.listening.ListeningTestListRequestDto;
import com.parrotalk.backend.dto.listening.ListeningTestSummaryDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ListeningTestRepositoryCustom {
    Page<ListeningTestSummaryDto> findPublicSummaries(ListeningTestListRequestDto request, Pageable pageable);
    Page<ListeningTestSummaryDto> findOwnerSummaries(UUID ownerId, Pageable pageable);
}
