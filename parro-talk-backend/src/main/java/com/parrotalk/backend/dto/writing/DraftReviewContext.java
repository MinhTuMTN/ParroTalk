package com.parrotalk.backend.dto.writing;

import com.parrotalk.backend.constant.DifficultyScale;
import java.util.List;

/**
 * Read-only snapshot of a writing session used to evaluate a learner's draft outside DB transactions.
 *
 * @param coreIdeaSummaryVn Vietnamese summary of the core idea
 * @param scaleType         target proficiency scale (CEFR or IELTS)
 * @param targetLevel       normalized target proficiency level
 * @param suggestedTerms    suggested vocabulary/expressions/patterns from the session
 * @author MinhTuMTN
 */
public record DraftReviewContext(
        String coreIdeaSummaryVn,
        DifficultyScale scaleType,
        String targetLevel,
        List<String> suggestedTerms) {
}
