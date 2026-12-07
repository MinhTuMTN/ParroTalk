package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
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

@Entity
@Table(name = "ielts_writing_prompts", indexes = {
        @Index(name = "idx_ielts_prompts_filter", columnList = "module, task_type, question_type, is_published"),
        @Index(name = "idx_ielts_prompts_creator", columnList = "created_by_user_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE ielts_writing_prompts SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class IeltsWritingPrompt extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "slug", unique = true, length = 120)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "module", nullable = false, length = 20)
    private IeltsModule module;

    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false, length = 16)
    private IeltsTaskType taskType;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 40)
    private IeltsQuestionType questionType;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "topic", nullable = false, length = 100)
    private String topic;

    @Column(name = "prompt_text", nullable = false, columnDefinition = "TEXT")
    private String promptText;

    @Column(name = "bullet_points_json", columnDefinition = "TEXT")
    private String bulletPointsJson;

    @Column(name = "expected_tone", length = 32)
    private String expectedTone;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "chart_config_json", columnDefinition = "TEXT")
    private String chartConfigJson;

    @Column(name = "visual_data_spec_json", columnDefinition = "TEXT")
    private String visualDataSpecJson;

    @Column(name = "min_words", nullable = false)
    private Integer minWords;

    @Column(name = "recommended_minutes", nullable = false)
    private Integer recommendedMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 24)
    @Builder.Default
    private IeltsPromptSource source = IeltsPromptSource.CURATED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdByUser;

    @Column(name = "is_published", nullable = false)
    @Builder.Default
    private Boolean isPublished = Boolean.TRUE;

    @Column(name = "difficulty_band", length = 16)
    private String difficultyBand;

    @Column(name = "coaching_cache_json", columnDefinition = "TEXT")
    private String coachingCacheJson;
}
