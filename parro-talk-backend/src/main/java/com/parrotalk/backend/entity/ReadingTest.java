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

/**
 * Persistent entity representing an IELTS Reading test with passages, question groups, and answer keys.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "reading_tests", indexes = {
        @Index(name = "idx_reading_tests_visibility_created", columnList = "visibility, status, created_at"),
        @Index(name = "idx_reading_tests_owner_created", columnList = "owner_id, created_at"),
        @Index(name = "idx_reading_tests_public_category", columnList = "visibility, status, category, created_at"),
        @Index(name = "idx_reading_tests_public_cefr", columnList = "visibility, status, cefr_level, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE reading_tests SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ReadingTest extends BaseEntity {

    /** Unique test identifier */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** User who uploaded or created the test, or null for system-seeded tests */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    /** Display title of the reading test */
    @Column(name = "title", nullable = false, length = 300)
    private String title;

    /** IELTS Reading module type (Academic or General Training) */
    @Enumerated(EnumType.STRING)
    @Column(name = "test_type", nullable = false, length = 32)
    @Builder.Default
    private ReadingTestType testType = ReadingTestType.ACADEMIC;

    /** Visibility scope of the test (PUBLIC or PRIVATE) */
    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    @Builder.Default
    private ReadingTestVisibility visibility = ReadingTestVisibility.PRIVATE;

    /** Readiness status of the test */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private ReadingTestStatus status = ReadingTestStatus.READY;

    /** Origin source type of the test content */
    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    @Builder.Default
    private ReadingSourceType sourceType = ReadingSourceType.TEXT_PASTE;

    /** Original uploaded file name, if applicable */
    @Column(name = "source_file_name", length = 255)
    private String sourceFileName;

    /** Number of passages included in the test */
    @Column(name = "passage_count", nullable = false)
    @Builder.Default
    private int passageCount = 1;

    /** Total number of questions across all passages */
    @Column(name = "total_questions", nullable = false)
    @Builder.Default
    private int totalQuestions = 0;

    /** Recommended completion time in minutes */
    @Column(name = "recommended_time_minutes", nullable = false)
    @Builder.Default
    private int recommendedTimeMinutes = 60;

    /** Provenance of the test's answer key */
    @Enumerated(EnumType.STRING)
    @Column(name = "answer_source", nullable = false, length = 32)
    @Builder.Default
    private ReadingAnswerSource answerSource = ReadingAnswerSource.MISSING;

    /** JSON array of reading passages */
    @Column(name = "passages_json", nullable = false, columnDefinition = "TEXT")
    private String passagesJson;

    /** JSON array of question groups */
    @Column(name = "question_groups_json", nullable = false, columnDefinition = "TEXT")
    private String questionGroupsJson;

    /** JSON map or list of answer specifications */
    @Column(name = "answer_key_json", columnDefinition = "TEXT")
    private String answerKeyJson;

    /** Comma-separated question type tags for filtering */
    @Column(name = "question_type_tags", length = 500)
    private String questionTypeTags;

    /** Book or collection category for catalog grouping */
    @Column(name = "category", length = 120)
    private String category;

    /** CEFR proficiency level (A1, A2, B1, B2, C1, C2) */
    @Column(name = "cefr_level", length = 16)
    private String cefrLevel;
}
