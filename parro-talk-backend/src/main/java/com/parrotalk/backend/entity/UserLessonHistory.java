package com.parrotalk.backend.entity;

import java.util.UUID;

import com.parrotalk.backend.constant.DictationMode;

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

/**
 * User lesson history entity.
 * 
 * @author MinhTuMTN
 */
@Entity
@Table(name = "user_lesson_history", indexes = {
        @Index(name = "idx_user_lesson_history_user", columnList = "user_id"),
        @Index(name = "idx_user_lesson_history_lesson", columnList = "lesson_id"),
        @Index(name = "idx_user_lesson_history_user_lesson_submitted", columnList = "user_id, lesson_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE user_lesson_history SET is_deleted = true WHERE history_id = ?")
@SQLRestriction("is_deleted = false")
public class UserLessonHistory extends BaseEntity {

    /** User lesson history ID */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID historyId;

    /** User */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Lesson */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id", nullable = false)
    private Lesson lesson;

    /** Overall score */
    @Column(name = "overall_score", nullable = false)
    private int overallScore;

    /** Total time spent */
    @Column(name = "total_time_spent")
    private Integer totalTimeSpent;

    /** Dictation practice mode */
    @Enumerated(EnumType.STRING)
    @Column(name = "dictation_mode", nullable = false, length = 16)
    @Builder.Default
    private DictationMode dictationMode = DictationMode.FULL;
}
