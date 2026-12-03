package com.parrotalk.backend.dto.writing;

import java.util.List;

/**
 * Combined lists of suggested terms detected as used vs missing in a learner's draft.
 *
 * @param usedTerms    suggested terms found in the draft
 * @param missingTerms suggested terms not yet used in the draft
 * @author MinhTuMTN
 */
public record MergedTerms(List<String> usedTerms, List<String> missingTerms) {
}
