package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.Sm2Rating;
import com.parrotalk.backend.entity.UserVocabularyListProgress;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * SM-2 Spaced Repetition System engine for Custom Vocabulary Lists.
 *
 * @author MinhTuMTN
 */
@Service
public class CustomListSrsService {

    public static final String MASTERY_NEW = "NEW";
    public static final String MASTERY_LEARNING = "LEARNING";
    public static final String MASTERY_REVIEWING = "REVIEWING";
    public static final String MASTERY_MASTERED = "MASTERED";

    public Sm2Rating resolveRating(@Nullable String selfRating, boolean isCorrect, boolean usedHint) {
        if (StringUtils.isNotBlank(selfRating)) {
            try {
                return Sm2Rating.valueOf(selfRating.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // fall through to correctness mapping
            }
        }
        if (!isCorrect) {
            return Sm2Rating.AGAIN;
        }
        return usedHint ? Sm2Rating.HARD : Sm2Rating.GOOD;
    }

    public void applyReview(UserVocabularyListProgress progress, Sm2Rating rating, LocalDateTime now) {
        double easeFactor = progress.getEaseFactor() != null ? progress.getEaseFactor() : 2.5;
        int intervalDays = progress.getIntervalDays() != null ? progress.getIntervalDays() : 0;
        int repetitions = progress.getRepetitions() != null ? progress.getRepetitions() : 0;
        int lapses = progress.getLapses() != null ? progress.getLapses() : 0;
        int correctCount = progress.getCorrectCount() != null ? progress.getCorrectCount() : 0;
        int wrongCount = progress.getWrongCount() != null ? progress.getWrongCount() : 0;

        int sm2Quality = toSm2Quality(rating);

        if (rating == Sm2Rating.AGAIN) {
            repetitions = 0;
            intervalDays = 0;
            lapses++;
            wrongCount++;
            progress.setNextReviewAt(now.plusHours(4));
            progress.setMasteryLevel(MASTERY_LEARNING);
        } else {
            intervalDays = computeNextIntervalDays(repetitions, intervalDays, easeFactor, rating);
            repetitions++;
            correctCount++;
            progress.setNextReviewAt(now.plusDays(intervalDays));
            if (repetitions >= 3 && intervalDays >= 14) {
                progress.setMasteryLevel(MASTERY_MASTERED);
            } else if (repetitions >= 1) {
                progress.setMasteryLevel(MASTERY_REVIEWING);
            } else {
                progress.setMasteryLevel(MASTERY_LEARNING);
            }
        }

        double nextEase = easeFactor + (0.1 - (5 - sm2Quality) * (0.08 + (5 - sm2Quality) * 0.02));
        easeFactor = Math.max(1.3, Math.round(nextEase * 100.0) / 100.0);

        progress.setEaseFactor(easeFactor);
        progress.setIntervalDays(intervalDays);
        progress.setRepetitions(repetitions);
        progress.setLapses(lapses);
        progress.setCorrectCount(correctCount);
        progress.setWrongCount(wrongCount);
        progress.setLastPracticedAt(now);
    }

    public Map<String, String> projectIntervals(@Nullable UserVocabularyListProgress progress) {
        double easeFactor = progress != null && progress.getEaseFactor() != null ? progress.getEaseFactor() : 2.5;
        int intervalDays = progress != null && progress.getIntervalDays() != null ? progress.getIntervalDays() : 0;
        int repetitions = progress != null && progress.getRepetitions() != null ? progress.getRepetitions() : 0;

        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("AGAIN", "4 giờ");
        labels.put("HARD", formatDaysLabel(computeNextIntervalDays(repetitions, intervalDays, easeFactor, Sm2Rating.HARD)));
        labels.put("GOOD", formatDaysLabel(computeNextIntervalDays(repetitions, intervalDays, easeFactor, Sm2Rating.GOOD)));
        labels.put("EASY", formatDaysLabel(computeNextIntervalDays(repetitions, intervalDays, easeFactor, Sm2Rating.EASY)));
        return labels;
    }

    public String formatNextReviewLabel(@Nullable UserVocabularyListProgress progress, LocalDateTime now) {
        if (progress == null || progress.getNextReviewAt() == null) {
            return "Chưa lên lịch";
        }
        LocalDateTime next = progress.getNextReviewAt();
        if (!next.isAfter(now)) {
            return "Đến hạn ôn ngay";
        }
        long hours = Duration.between(now, next).toHours();
        if (hours < 24) {
            long effectiveHours = Math.max(1L, hours);
            return "Ôn lại sau " + effectiveHours + " giờ";
        }
        int intervalDays = progress.getIntervalDays() != null ? progress.getIntervalDays() : 0;
        long days = Math.max(intervalDays, Math.max(1L, Math.round(Duration.between(now, next).toMinutes() / 1440.0)));
        return "Ôn lại sau " + days + " ngày";
    }

    public boolean isDue(@Nullable UserVocabularyListProgress progress, LocalDateTime now) {
        return progress != null
                && progress.getNextReviewAt() != null
                && !progress.getNextReviewAt().isAfter(now);
    }

    private static int toSm2Quality(Sm2Rating rating) {
        return switch (rating) {
            case EASY -> 5;
            case GOOD -> 4;
            case HARD -> 3;
            case AGAIN -> 0;
        };
    }

    private static int computeNextIntervalDays(
            int repetitions, int currentInterval, double easeFactor, Sm2Rating rating) {
        if (repetitions <= 0) {
            return rating == Sm2Rating.EASY ? 4 : 1;
        }
        if (repetitions == 1) {
            return switch (rating) {
                case HARD -> 4;
                case EASY -> 8;
                case GOOD, AGAIN -> 6;
            };
        }
        double base = Math.max(1, currentInterval);
        return switch (rating) {
            case HARD -> Math.max(1, (int) Math.round(base * 1.2));
            case EASY -> Math.max(1, (int) Math.round(base * easeFactor * 1.3));
            case GOOD, AGAIN -> Math.max(1, (int) Math.round(base * easeFactor));
        };
    }

    private static String formatDaysLabel(int days) {
        return Math.max(1, days) + " ngày";
    }
}
