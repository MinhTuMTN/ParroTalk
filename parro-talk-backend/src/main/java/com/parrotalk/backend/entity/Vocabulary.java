package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.VocabularyDataSource;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Normalized core Vocabulary entity storing headwords, pronunciations, senses, idioms, and phrasal verbs.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "vocabularies", indexes = {
        @Index(name = "idx_vocabularies_normalized_word", columnList = "normalized_word")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_vocabularies_normalized_word", columnNames = {"normalized_word"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE vocabularies SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class Vocabulary extends BaseEntity {

    /** Unique identifier of the vocabulary entry */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Display headword or phrase */
    @Column(nullable = false)
    private String word;

    /** Lowercased, trimmed canonical lookup key */
    @Column(name = "normalized_word", nullable = false)
    private String normalizedWord;

    /** Concise Vietnamese summary meaning */
    @Column(name = "common_meaning_vn", length = 500)
    private String commonMeaningVn;

    /** Inflected or derived word forms stored as JSONB */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "word_forms", nullable = false, columnDefinition = "jsonb")
    @Builder.Default
    private List<String> wordForms = new ArrayList<>();

    /** Origin data source of the vocabulary entry */
    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 40)
    @Builder.Default
    private VocabularyDataSource dataSource = VocabularyDataSource.IMPORT_JSON;

    /** Legacy serialized JSON representation of word forms */
    @Column(name = "word_forms_json", columnDefinition = "TEXT")
    private String wordFormsJson;

    /** Whether this vocabulary entry has been curated by AI */
    @Column(name = "is_ai_curated", nullable = false)
    @Builder.Default
    private Boolean isAiCurated = false;

    /** Timestamp when AI curation completed */
    @Column(name = "curated_at")
    private LocalDateTime curatedAt;

    /** Provider/model identifier that performed curation */
    @Column(name = "curated_by_model", length = 120)
    private String curatedByModel;

    /** Monotonically incremented curation schema/prompt version */
    @Column(name = "curation_version", nullable = false)
    @Builder.Default
    private Integer curationVersion = 0;

    /** Pronunciations (US/UK IPA and audio URLs) */
    @OneToMany(mappedBy = "vocabulary", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<VocabularyPronunciation> pronunciations = new ArrayList<>();

    /** Distinct dictionary senses for this word */
    @OneToMany(mappedBy = "vocabulary", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<VocabularySense> senses = new ArrayList<>();

    /** Idiomatic expressions associated with this word */
    @OneToMany(mappedBy = "vocabulary", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<Idiom> idioms = new ArrayList<>();

    /** Phrasal verbs associated with this word */
    @OneToMany(mappedBy = "vocabulary", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<PhrasalVerb> phrasalVerbs = new ArrayList<>();
}
