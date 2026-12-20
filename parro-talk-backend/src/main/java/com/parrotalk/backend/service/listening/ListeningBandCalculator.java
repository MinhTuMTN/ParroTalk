package com.parrotalk.backend.service.listening;

import lombok.Value;

/**
 * Computes official IELTS Listening Band scores (0.0 - 9.0), unified across Academic and General Training.
 * Scales proportionally to 40 questions when practicing a subset of Parts.
 *
 * @author MinhTuMTN
 */
public final class ListeningBandCalculator {

    @Value
    public static class BandCalculation {
        double band;
        String scaledNote;
    }

    private ListeningBandCalculator() {
    }

    public static BandCalculation calculate(int correctCount, int totalQuestions) {
        if (totalQuestions <= 0) {
            return new BandCalculation(0.0, null);
        }

        int safeCorrect = Math.max(0, Math.min(correctCount, totalQuestions));
        int scoreOutOf40;
        String note = null;
        if (totalQuestions == 40) {
            scoreOutOf40 = safeCorrect;
        } else {
            scoreOutOf40 = (int) Math.round((safeCorrect * 40.0) / totalQuestions);
            note = String.format(
                    "Quy đổi từ %d/%d câu (tương đương %d/40 câu chuẩn IELTS Listening)",
                    safeCorrect, totalQuestions, scoreOutOf40);
        }

        return new BandCalculation(lookupListeningBand(scoreOutOf40), note);
    }

    /**
     * Maps a normalized 0–40 raw score to the unified official IELTS Listening band table.
     */
    public static double lookupListeningBand(int scoreOutOf40) {
        if (scoreOutOf40 >= 39) return 9.0;
        if (scoreOutOf40 >= 37) return 8.5;
        if (scoreOutOf40 >= 35) return 8.0;
        if (scoreOutOf40 >= 32) return 7.5;
        if (scoreOutOf40 >= 30) return 7.0;
        if (scoreOutOf40 >= 26) return 6.5;
        if (scoreOutOf40 >= 23) return 6.0;
        if (scoreOutOf40 >= 18) return 5.5;
        if (scoreOutOf40 >= 16) return 5.0;
        if (scoreOutOf40 >= 13) return 4.5;
        if (scoreOutOf40 >= 11) return 4.0;
        if (scoreOutOf40 >= 8) return 3.5;
        if (scoreOutOf40 >= 6) return 3.0;
        if (scoreOutOf40 >= 4) return 2.5;
        if (scoreOutOf40 >= 2) return 2.0;
        if (scoreOutOf40 >= 1) return 1.0;
        return 0.0;
    }
}
