package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parrotalk.backend.constant.Sm2Rating;
import com.parrotalk.backend.entity.UserVocabularyListProgress;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CustomListSrsServiceTest {

    private CustomListSrsService srsService;

    @BeforeEach
    void setUp() {
        srsService = new CustomListSrsService();
    }

    @Test
    void againRatingShouldResetRepetitionsIncrementLapsesAndScheduleFourHours() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 8, 10, 0);
        UserVocabularyListProgress progress = UserVocabularyListProgress.builder()
                .masteryLevel(CustomListSrsService.MASTERY_REVIEWING)
                .easeFactor(2.5)
                .intervalDays(6)
                .repetitions(2)
                .lapses(0)
                .correctCount(2)
                .wrongCount(0)
                .build();

        srsService.applyReview(progress, Sm2Rating.AGAIN, now);

        assertThat(progress.getRepetitions()).isZero();
        assertThat(progress.getIntervalDays()).isZero();
        assertThat(progress.getLapses()).isEqualTo(1);
        assertThat(progress.getWrongCount()).isEqualTo(1);
        assertThat(progress.getMasteryLevel()).isEqualTo(CustomListSrsService.MASTERY_LEARNING);
        assertThat(progress.getNextReviewAt()).isEqualTo(now.plusHours(4));
        assertThat(progress.getEaseFactor()).isLessThan(2.5).isGreaterThanOrEqualTo(1.3);
    }

    @Test
    void goodRatingShouldProgressIntervalsAndReachMastered() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 8, 10, 0);
        UserVocabularyListProgress progress = UserVocabularyListProgress.builder()
                .masteryLevel(CustomListSrsService.MASTERY_NEW)
                .easeFactor(2.5)
                .intervalDays(0)
                .repetitions(0)
                .lapses(0)
                .correctCount(0)
                .wrongCount(0)
                .build();

        srsService.applyReview(progress, Sm2Rating.GOOD, now);
        assertThat(progress.getIntervalDays()).isEqualTo(1);
        assertThat(progress.getRepetitions()).isEqualTo(1);
        assertThat(progress.getMasteryLevel()).isEqualTo(CustomListSrsService.MASTERY_REVIEWING);

        srsService.applyReview(progress, Sm2Rating.GOOD, now.plusDays(1));
        assertThat(progress.getIntervalDays()).isEqualTo(6);
        assertThat(progress.getRepetitions()).isEqualTo(2);

        srsService.applyReview(progress, Sm2Rating.GOOD, now.plusDays(7));
        assertThat(progress.getRepetitions()).isEqualTo(3);
        assertThat(progress.getIntervalDays()).isGreaterThanOrEqualTo(14);
        assertThat(progress.getMasteryLevel()).isEqualTo(CustomListSrsService.MASTERY_MASTERED);
    }

    @Test
    void repeatedAgainShouldNotDropEaseFactorBelowFloor() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 8, 10, 0);
        UserVocabularyListProgress progress = UserVocabularyListProgress.builder()
                .easeFactor(1.4)
                .build();

        for (int i = 0; i < 10; i++) {
            srsService.applyReview(progress, Sm2Rating.AGAIN, now.plusHours(i));
        }
        assertThat(progress.getEaseFactor()).isEqualTo(1.3);
    }

    @Test
    void resolveRatingAndProjectedIntervalsShouldBeAccurate() {
        assertThat(srsService.resolveRating(null, false, false)).isEqualTo(Sm2Rating.AGAIN);
        assertThat(srsService.resolveRating(null, true, true)).isEqualTo(Sm2Rating.HARD);
        assertThat(srsService.resolveRating(null, true, false)).isEqualTo(Sm2Rating.GOOD);
        assertThat(srsService.resolveRating("easy", false, false)).isEqualTo(Sm2Rating.EASY);

        UserVocabularyListProgress fresh = UserVocabularyListProgress.builder()
                .easeFactor(2.5)
                .repetitions(0)
                .intervalDays(0)
                .build();
        Map<String, String> projected = srsService.projectIntervals(fresh);
        assertThat(projected.get("AGAIN")).isEqualTo("4 giờ");
        assertThat(projected.get("HARD")).isEqualTo("1 ngày");
        assertThat(projected.get("GOOD")).isEqualTo("1 ngày");
        assertThat(projected.get("EASY")).isEqualTo("4 ngày");

        LocalDateTime now = LocalDateTime.of(2026, 12, 8, 10, 0);
        fresh.setNextReviewAt(now.minusMinutes(1));
        assertThat(srsService.isDue(fresh, now)).isTrue();
        fresh.setNextReviewAt(now.plusDays(2));
        assertThat(srsService.isDue(fresh, now)).isFalse();
    }
}
