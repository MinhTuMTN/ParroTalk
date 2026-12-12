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

/**
 * Persistent entity representing an IELTS Reading practice or exam session.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "reading_sessions", indexes = {
        @Index(name = "idx_reading_sessions_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_reading_sessions_test", columnList = "test_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE reading_sessions SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ReadingSession extends BaseEntity {

    /** Unique session identifier */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Authenticated owner of the session */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    /** Reading test being practiced in this session */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_id", nullable = false)
    private ReadingTest test;

    /** Practice mode (EXAM or DICTIONARY) */
    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 24)
    private ReadingPracticeMode mode;

    /** Timer behavior mode for the session */
    @Enumerated(EnumType.STRING)
    @Column(name = "timer_mode", nullable = false, length = 24)
    @Builder.Default
    private ReadingTimerMode timerMode = ReadingTimerMode.COUNTDOWN;

    /** JSON array of selected passage numbers */
    @Column(name = "selected_passages_json", nullable = false, columnDefinition = "TEXT")
    private String selectedPassagesJson;

    /** Optional time limit in seconds for countdown mode */
    @Column(name = "time_limit_seconds")
    private Integer timeLimitSeconds;

    /** Total elapsed seconds recorded for the session */
    @Column(name = "elapsed_seconds", nullable = false)
    @Builder.Default
    private int elapsedSeconds = 0;

    /** Current lifecycle status of the session */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    @Builder.Default
    private ReadingSessionStatus status = ReadingSessionStatus.IN_PROGRESS;

    /** JSON map of question number to user-entered answer */
    @Column(name = "user_answers_json", columnDefinition = "TEXT")
    private String userAnswersJson;

    /** JSON array of flagged question numbers for review */
    @Column(name = "review_flags_json", columnDefinition = "TEXT")
    private String reviewFlagsJson;

    /** JSON array of text highlights and annotations */
    @Column(name = "highlights_json", columnDefinition = "TEXT")
    private String highlightsJson;

    /** JSON object storing user UI preferences for the reading workspace */
    @Column(name = "ui_preferences_json", columnDefinition = "TEXT")
    private String uiPreferencesJson;

    /** Number of correctly answered questions after submission */
    @Column(name = "correct_count")
    private Integer correctCount;

    /** Total number of gradable questions in the session */
    @Column(name = "total_questions")
    private Integer totalQuestions;

    /** Percentage of correct answers (0-100) */
    @Column(name = "accuracy_percent")
    private Double accuracyPercent;

    /** Estimated IELTS Reading band score */
    @Column(name = "estimated_band")
    private Double estimatedBand;

    /** JSON-serialized detailed grading breakdown */
    @Column(name = "grading_result_json", columnDefinition = "TEXT")
    private String gradingResultJson;

    /** Timestamp when the session was submitted */
    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;
}
