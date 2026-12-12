package com.parrotalk.backend.service.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import lombok.Value;

/**
 * Computes official IELTS Reading Band scores (0.0 - 9.0) for Academic and General Training tests,
 * scaling proportionally when practicing a subset of passages (fewer or more than 40 questions).
 *
 * @author MinhTuMTN
 */
public final class ReadingBandCalculator {

    /**
     * Result container holding the computed IELTS band and optional scaling note.
     *
     * @author MinhTuMTN
     */
    @Value
    public static class BandCalculation {
        /** Computed IELTS Reading band score (0.0 - 9.0) */
        double band;

        /** Explanatory note when raw score was scaled to 40 questions */
        String scaledNote;
    }

    /**
     * Private constructor to prevent instantiation of utility class.
     */
    private ReadingBandCalculator() {
    }

    /**
     * Calculates the IELTS Reading band score from raw correct count and total question count.
     *
     * @param correctCount   number of correct answers
     * @param totalQuestions total number of graded questions
     * @param testType       IELTS module type (Academic or General Training)
     * @return band calculation result with optional scaling note
     */
    public static BandCalculation calculate(int correctCount, int totalQuestions, ReadingTestType testType) {
        if (totalQuestions <= 0) {
            return new BandCalculation(0.0, null);
        }

        int safeCorrect = Math.max(0, Math.min(correctCount, totalQuestions));
        int scoreOutOf40;
        String note = null;
        // Scale proportionally to 40 questions when practicing a partial passage subset
        if (totalQuestions == 40) {
            scoreOutOf40 = safeCorrect;
        } else {
            scoreOutOf40 = (int) Math.round((safeCorrect * 40.0) / totalQuestions);
            note = String.format(
                    "Quy đổi từ %d/%d câu (tương đương %d/40 câu chuẩn IELTS)",
                    safeCorrect, totalQuestions, scoreOutOf40);
        }

        double band = testType == ReadingTestType.GENERAL_TRAINING
                ? lookupGeneralTrainingBand(scoreOutOf40)
                : lookupAcademicBand(scoreOutOf40);

        return new BandCalculation(band, note);
    }

    /**
     * Maps a 0-40 score to the official IELTS Academic Reading band table.
     *
     * @param scoreOutOf40 normalized score out of 40
     * @return IELTS band score (0.0 - 9.0)
     */
    public static double lookupAcademicBand(int scoreOutOf40) {
        if (scoreOutOf40 >= 39) return 9.0;
        if (scoreOutOf40 >= 37) return 8.5;
        if (scoreOutOf40 >= 35) return 8.0;
        if (scoreOutOf40 >= 33) return 7.5;
        if (scoreOutOf40 >= 30) return 7.0;
        if (scoreOutOf40 >= 27) return 6.5;
        if (scoreOutOf40 >= 23) return 6.0;
        if (scoreOutOf40 >= 19) return 5.5;
        if (scoreOutOf40 >= 15) return 5.0;
        if (scoreOutOf40 >= 13) return 4.5;
        if (scoreOutOf40 >= 10) return 4.0;
        if (scoreOutOf40 >= 8) return 3.5;
        if (scoreOutOf40 >= 6) return 3.0;
        if (scoreOutOf40 >= 4) return 2.5;
        if (scoreOutOf40 >= 2) return 2.0;
        if (scoreOutOf40 >= 1) return 1.0;
        return 0.0;
    }

    /**
     * Maps a 0-40 score to the official IELTS General Training Reading band table.
     *
     * @param scoreOutOf40 normalized score out of 40
     * @return IELTS band score (0.0 - 9.0)
     */
    public static double lookupGeneralTrainingBand(int scoreOutOf40) {
        if (scoreOutOf40 >= 40) return 9.0;
        if (scoreOutOf40 >= 39) return 8.5;
        if (scoreOutOf40 >= 37) return 8.0;
        if (scoreOutOf40 == 36) return 7.5;
        if (scoreOutOf40 >= 34) return 7.0;
        if (scoreOutOf40 >= 32) return 6.5;
        if (scoreOutOf40 >= 30) return 6.0;
        if (scoreOutOf40 >= 27) return 5.5;
        if (scoreOutOf40 >= 23) return 5.0;
        if (scoreOutOf40 >= 19) return 4.5;
        if (scoreOutOf40 >= 15) return 4.0;
        if (scoreOutOf40 >= 12) return 3.5;
        if (scoreOutOf40 >= 9) return 3.0;
        if (scoreOutOf40 >= 6) return 2.5;
        if (scoreOutOf40 >= 3) return 2.0;
        if (scoreOutOf40 >= 1) return 1.0;
        return 0.0;
    }
}
