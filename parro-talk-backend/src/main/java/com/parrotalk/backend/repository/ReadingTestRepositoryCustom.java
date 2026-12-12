package com.parrotalk.backend.repository;

import com.parrotalk.backend.dto.reading.ReadingTestListRequestDto;
import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Custom projection queries for {@link com.parrotalk.backend.entity.ReadingTest}
 * that avoid fetching large JSON columns on hub listing endpoints.
 *
 * @author MinhTuMTN
 */
public interface ReadingTestRepositoryCustom {

    /**
     * Finds paginated public ready reading test summaries without loading passage/question/answer JSON blobs.
     *
     * @param request filter criteria
     * @param pageable pagination parameters
     * @return paginated summary DTOs
     */
    Page<ReadingTestSummaryDto> findPublicSummaries(ReadingTestListRequestDto request, Pageable pageable);

    /**
     * Finds paginated reading test summaries owned by a specific user without loading JSON blobs.
     *
     * @param ownerId owner user ID
     * @param pageable pagination parameters
     * @return paginated summary DTOs
     */
    Page<ReadingTestSummaryDto> findOwnerSummaries(UUID ownerId, Pageable pageable);
}
