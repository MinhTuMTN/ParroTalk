package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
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
@Table(name = "reading_tests", indexes = {
        @Index(name = "idx_reading_tests_visibility_created", columnList = "visibility, status, created_at"),
        @Index(name = "idx_reading_tests_owner_created", columnList = "owner_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE reading_tests SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ReadingTest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "test_type", nullable = false, length = 32)
    @Builder.Default
    private ReadingTestType testType = ReadingTestType.ACADEMIC;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    @Builder.Default
    private ReadingTestVisibility visibility = ReadingTestVisibility.PRIVATE;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private ReadingTestStatus status = ReadingTestStatus.READY;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    @Builder.Default
    private ReadingSourceType sourceType = ReadingSourceType.TEXT_PASTE;

    @Column(name = "source_file_name", length = 255)
    private String sourceFileName;

    @Column(name = "passage_count", nullable = false)
    @Builder.Default
    private int passageCount = 1;

    @Column(name = "total_questions", nullable = false)
    @Builder.Default
    private int totalQuestions = 0;

    @Column(name = "recommended_time_minutes", nullable = false)
    @Builder.Default
    private int recommendedTimeMinutes = 60;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer_source", nullable = false, length = 32)
    @Builder.Default
    private ReadingAnswerSource answerSource = ReadingAnswerSource.MISSING;

    @Column(name = "system_seed", nullable = false)
    @Builder.Default
    private boolean systemSeed = false;

    @Column(name = "seed_slug", unique = true, length = 120)
    private String seedSlug;

    @Column(name = "passages_json", nullable = false, columnDefinition = "TEXT")
    private String passagesJson;

    @Column(name = "question_groups_json", nullable = false, columnDefinition = "TEXT")
    private String questionGroupsJson;

    @Column(name = "answer_key_json", columnDefinition = "TEXT")
    private String answerKeyJson;

    @Column(name = "question_type_tags", length = 500)
    private String questionTypeTags;
}
