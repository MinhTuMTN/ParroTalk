package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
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

import java.util.UUID;

/**
 * Persistent entity representing an IELTS Listening test with audio parts,
 * question groups, transcripts, and answer keys.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "listening_tests", indexes = {
        @Index(name = "idx_listening_tests_visibility_created", columnList = "visibility, status, created_at"),
        @Index(name = "idx_listening_tests_owner_created", columnList = "owner_id, created_at"),
        @Index(name = "idx_listening_tests_public_category", columnList = "visibility, status, category, created_at"),
        @Index(name = "idx_listening_tests_public_cefr", columnList = "visibility, status, cefr_level, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE listening_tests SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ListeningTest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    @Builder.Default
    private ListeningTestVisibility visibility = ListeningTestVisibility.PRIVATE;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private ListeningTestStatus status = ListeningTestStatus.READY;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    @Builder.Default
    private ListeningSourceType sourceType = ListeningSourceType.AUDIO_UPLOAD;

    @Column(name = "source_file_name", length = 255)
    private String sourceFileName;

    @Enumerated(EnumType.STRING)
    @Column(name = "audio_mode", nullable = false, length = 24)
    @Builder.Default
    private ListeningAudioMode audioMode = ListeningAudioMode.SINGLE_COMBINED;

    @Column(name = "audio_url", columnDefinition = "TEXT")
    private String audioUrl;

    @Column(name = "audio_duration_seconds", nullable = false)
    @Builder.Default
    private int audioDurationSeconds = 0;

    @Column(name = "part_count", nullable = false)
    @Builder.Default
    private int partCount = 4;

    @Column(name = "total_questions", nullable = false)
    @Builder.Default
    private int totalQuestions = 0;

    @Column(name = "recommended_time_minutes", nullable = false)
    @Builder.Default
    private int recommendedTimeMinutes = 32;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer_source", nullable = false, length = 32)
    @Builder.Default
    private ListeningAnswerSource answerSource = ListeningAnswerSource.MISSING;

    @Enumerated(EnumType.STRING)
    @Column(name = "transcript_status", nullable = false, length = 24)
    @Builder.Default
    private ListeningTranscriptStatus transcriptStatus = ListeningTranscriptStatus.NONE;

    @Column(name = "system_seed", nullable = false)
    @Builder.Default
    private boolean systemSeed = false;

    @Column(name = "seed_slug", length = 120, unique = true)
    private String seedSlug;

    @Column(name = "parts_json", nullable = false, columnDefinition = "TEXT")
    private String partsJson;

    @Column(name = "question_groups_json", nullable = false, columnDefinition = "TEXT")
    private String questionGroupsJson;

    @Column(name = "answer_key_json", columnDefinition = "TEXT")
    private String answerKeyJson;

    @Column(name = "question_type_tags", length = 500)
    private String questionTypeTags;

    @Column(name = "category", length = 120)
    private String category;

    @Column(name = "cefr_level", length = 16)
    private String cefrLevel;
}
