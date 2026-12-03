package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.VocabularyDataSource;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
 * Individual meaning sense belonging to a {@link Vocabulary} entry.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "vocabulary_senses", indexes = {
        @Index(name = "idx_vocabulary_senses_vocab", columnList = "vocabulary_id"),
        @Index(name = "idx_vocabulary_senses_topic", columnList = "topic_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE vocabulary_senses SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class VocabularySense extends BaseEntity {

    /** Unique identifier of the sense */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Parent vocabulary entity */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vocabulary_id", nullable = false)
    private Vocabulary vocabulary;

    /** Grammatical part of speech (e.g. noun, verb, adjective) */
    @Column(name = "part_of_speech", length = 100)
    private String partOfSpeech;

    /** CEFR difficulty level (A1..C2) */
    @Column(name = "cefr_level", length = 10)
    private String cefrLevel;

    /** Whether the CEFR level was inferred by AI rather than a dictionary source */
    @Column(name = "is_ai_cefr", nullable = false)
    @Builder.Default
    private Boolean isAiCefr = false;

    /** Origin data source of this sense */
    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 40)
    @Builder.Default
    private VocabularyDataSource dataSource = VocabularyDataSource.IMPORT_JSON;

    /** English definition */
    @Column(name = "definition_en", columnDefinition = "TEXT")
    private String definitionEn;

    /** Vietnamese translation of the definition */
    @Column(name = "definition_vn", columnDefinition = "TEXT")
    private String definitionVn;

    /** Primary English example sentence */
    @Column(name = "example_en", columnDefinition = "TEXT")
    private String exampleEn;

    /** Vietnamese translation of the primary example sentence */
    @Column(name = "example_vn", columnDefinition = "TEXT")
    private String exampleVn;

    /** Whether this sense is recommended by AI curation for learners */
    @Column(name = "is_recommended", nullable = false)
    @Builder.Default
    private Boolean isRecommended = false;

    /** Display priority order (lower values appear first) */
    @Column(name = "priority_order", nullable = false)
    @Builder.Default
    private Integer priorityOrder = 100;

    /** Vietnamese explanation of usage context and register */
    @Column(name = "usage_context_vn", columnDefinition = "TEXT")
    private String usageContextVn;

    /** Additional bilingual examples stored as JSONB */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "extra_examples_json", nullable = false, columnDefinition = "jsonb")
    @Builder.Default
    private List<Map<String, String>> extraExamples = new ArrayList<>();

    /** Canonical sense ID when this sense is a duplicate of another sense */
    @Column(name = "duplicate_of_sense_id")
    private UUID duplicateOfSenseId;

    /** Semantically related words stored as JSONB */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "related_words_json", nullable = false, columnDefinition = "jsonb")
    @Builder.Default
    private List<Map<String, String>> relatedWords = new ArrayList<>();

    /** Synonyms associated with this sense */
    @OneToMany(mappedBy = "sense", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<SenseSynonym> synonyms = new ArrayList<>();

    /** Antonyms associated with this sense */
    @OneToMany(mappedBy = "sense", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<SenseAntonym> antonyms = new ArrayList<>();

    /** Collocations associated with this sense */
    @OneToMany(mappedBy = "sense", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @Builder.Default
    private List<SenseCollocation> collocations = new ArrayList<>();

    /** Primary thematic topic for this sense */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topic_id")
    private Topic topic;

    /**
     * Backward-compatibility accessor returning the single {@link #topic} as an immutable list.
     *
     * @return singleton list containing {@link #topic}, or an empty list if unset
     */
    public List<Topic> getTopics() {
        return topic != null ? List.of(topic) : Collections.emptyList();
    }

    /**
     * Backward-compatibility mutator setting {@link #topic} from the first element of the given list.
     *
     * @param topics list of topics whose first entry is assigned
     */
    public void setTopics(List<Topic> topics) {
        this.topic = (topics != null && !topics.isEmpty()) ? topics.get(0) : null;
    }
}
