package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.LessonStudyNoteStatus;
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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * Persisted AI-generated study notes (overview, vocabulary, and sentence structures) for a listening lesson.
 */
@Entity
@Table(name = "lesson_study_notes", indexes = {
        @Index(name = "idx_lesson_study_notes_lesson", columnList = "lesson_id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_lesson_study_notes_lesson_lang", columnNames = {"lesson_id", "target_language"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE lesson_study_notes SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class LessonStudyNote extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id", nullable = false)
    private Lesson lesson;

    @Column(name = "target_language", nullable = false, length = 16)
    @Builder.Default
    private String targetLanguage = "vi";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    @Builder.Default
    private LessonStudyNoteStatus status = LessonStudyNoteStatus.PENDING;

    @Column(name = "content_json", columnDefinition = "TEXT")
    private String contentJson;

    @Column(name = "segments_checksum", length = 64)
    private String segmentsChecksum;

    @Column(length = 64)
    private String provider;

    @Column(length = 120)
    private String model;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;
}
