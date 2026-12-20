package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningSessionStatus;
import com.parrotalk.backend.constant.listening.ListeningTimerMode;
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
 * Persistent entity representing an IELTS Listening practice or exam session.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "listening_sessions", indexes = {
        @Index(name = "idx_listening_sessions_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_listening_sessions_test", columnList = "test_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE listening_sessions SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ListeningSession extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_id", nullable = false)
    private ListeningTest test;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 24)
    private ListeningPracticeMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "timer_mode", nullable = false, length = 24)
    @Builder.Default
    private ListeningTimerMode timerMode = ListeningTimerMode.COUNTDOWN;

    @Column(name = "selected_parts_json", nullable = false, columnDefinition = "TEXT")
    private String selectedPartsJson;

    @Column(name = "time_limit_seconds")
    private Integer timeLimitSeconds;

    @Column(name = "elapsed_seconds", nullable = false)
    @Builder.Default
    private int elapsedSeconds = 0;

    @Column(name = "audio_position_seconds", nullable = false)
    @Builder.Default
    private double audioPositionSeconds = 0.0;

    @Column(name = "active_part_number", nullable = false)
    @Builder.Default
    private int activePartNumber = 1;

    @Column(name = "audio_completed", nullable = false)
    @Builder.Default
    private boolean audioCompleted = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    @Builder.Default
    private ListeningSessionStatus status = ListeningSessionStatus.IN_PROGRESS;

    @Column(name = "user_answers_json", columnDefinition = "TEXT")
    private String userAnswersJson;

    @Column(name = "review_flags_json", columnDefinition = "TEXT")
    private String reviewFlagsJson;

    @Column(name = "highlights_json", columnDefinition = "TEXT")
    private String highlightsJson;

    @Column(name = "free_notes_json", columnDefinition = "TEXT")
    private String freeNotesJson;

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
