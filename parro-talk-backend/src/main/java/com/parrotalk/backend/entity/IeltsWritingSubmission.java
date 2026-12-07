package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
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
@Table(name = "ielts_writing_submissions", indexes = {
        @Index(name = "idx_ielts_submissions_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_ielts_submissions_dedup", columnList = "user_id, prompt_id, content_hash, status"),
        @Index(name = "idx_ielts_submissions_quota", columnList = "user_id, billed_to_quota, graded_at"),
        @Index(name = "idx_ielts_submissions_test", columnList = "test_id"),
        @Index(name = "idx_ielts_submissions_parent", columnList = "parent_submission_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE ielts_writing_submissions SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class IeltsWritingSubmission extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "test_id")
    private IeltsWritingTest test;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prompt_id", nullable = false)
    private IeltsWritingPrompt prompt;

    @Column(name = "parent_submission_id")
    private UUID parentSubmissionId;

    @Column(name = "revision_number", nullable = false)
    @Builder.Default
    private Integer revisionNumber = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "practice_mode", nullable = false, length = 20)
    @Builder.Default
    private IeltsPracticeMode practiceMode = IeltsPracticeMode.PRACTICE;

    @Column(name = "feedback_language", nullable = false, length = 8)
    @Builder.Default
    private String feedbackLanguage = "vi";

    @Column(name = "essay_text", nullable = false, columnDefinition = "TEXT")
    @Builder.Default
    private String essayText = "";

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    @Builder.Default
    private IeltsSubmissionStatus status = IeltsSubmissionStatus.DRAFT;

    @Column(name = "word_count", nullable = false)
    @Builder.Default
    private Integer wordCount = 0;

    @Column(name = "net_word_count", nullable = false)
    @Builder.Default
    private Integer netWordCount = 0;

    @Column(name = "time_spent_seconds", nullable = false)
    @Builder.Default
    private Integer timeSpentSeconds = 0;

    @Column(name = "ta_tr_band")
    private Integer taTrBand;

    @Column(name = "cc_band")
    private Integer ccBand;

    @Column(name = "lr_band")
    private Integer lrBand;

    @Column(name = "gra_band")
    private Integer graBand;

    @Column(name = "overall_band")
    private Double overallBand;

    @Column(name = "nlp_metrics_json", columnDefinition = "TEXT")
    private String nlpMetricsJson;

    @Column(name = "grading_result_json", columnDefinition = "TEXT")
    private String gradingResultJson;

    @Column(name = "model_used", length = 120)
    private String modelUsed;

    @Column(name = "billed_to_quota", nullable = false)
    @Builder.Default
    private Boolean billedToQuota = Boolean.FALSE;

    @Column(name = "graded_at")
    private LocalDateTime gradedAt;
}
