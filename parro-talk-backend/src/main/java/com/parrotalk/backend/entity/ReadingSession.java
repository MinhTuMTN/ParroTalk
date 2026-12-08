package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "reading_sessions", indexes = {
        @Index(name = "idx_reading_sessions_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_reading_sessions_test", columnList = "test_id"),
        @Index(name = "idx_reading_sessions_guest", columnList = "guest_token")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE reading_sessions SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ReadingSession extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "guest_token", length = 120)
    private String guestToken;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_id", nullable = false)
    private ReadingTest test;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 24)
    private ReadingPracticeMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "timer_mode", nullable = false, length = 24)
    @Builder.Default
    private ReadingTimerMode timerMode = ReadingTimerMode.COUNTDOWN;

    @Column(name = "selected_passages_json", nullable = false, columnDefinition = "TEXT")
    private String selectedPassagesJson;

    @Column(name = "time_limit_seconds")
    private Integer timeLimitSeconds;

    @Column(name = "elapsed_seconds", nullable = false)
    @Builder.Default
    private int elapsedSeconds = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    @Builder.Default
    private ReadingSessionStatus status = ReadingSessionStatus.IN_PROGRESS;

    @Column(name = "user_answers_json", columnDefinition = "TEXT")
    private String userAnswersJson;

    @Column(name = "review_flags_json", columnDefinition = "TEXT")
    private String reviewFlagsJson;

    @Column(name = "highlights_json", columnDefinition = "TEXT")
    private String highlightsJson;

    @Column(name = "ui_preferences_json", columnDefinition = "TEXT")
    private String uiPreferencesJson;

    @Column(name = "correct_count")
    private Integer correctCount;

    @Column(name = "total_questions")
    private Integer totalQuestions;

    @Column(name = "accuracy_percent")
    private Double accuracyPercent;

    @Column(name = "estimated_band")
    private Double estimatedBand;

    @Column(name = "grading_result_json", columnDefinition = "TEXT")
    private String gradingResultJson;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;
}
