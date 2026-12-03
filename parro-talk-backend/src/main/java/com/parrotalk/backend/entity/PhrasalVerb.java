package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.VocabularyDataSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * Phrasal verb expression linked to a {@link Vocabulary} entry.
 *
 * @author MinhTuMTN
 */
@Entity
@Table(name = "phrasal_verbs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE phrasal_verbs SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class PhrasalVerb extends BaseEntity {

    /** Unique identifier of the phrasal verb */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Parent vocabulary entity */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vocabulary_id", nullable = false)
    private Vocabulary vocabulary;

    /** Phrasal verb text */
    @Column(nullable = false)
    private String phrase;

    /** English definition of the phrasal verb */
    @Column(columnDefinition = "TEXT")
    private String definition;

    /** Vietnamese definition of the phrasal verb */
    @Column(name = "definition_vn", columnDefinition = "TEXT")
    private String definitionVn;

    /** English example sentence */
    @Column(columnDefinition = "TEXT")
    private String example;

    /** Vietnamese translation of the example sentence */
    @Column(name = "example_vn", columnDefinition = "TEXT")
    private String exampleVn;

    /** Origin data source */
    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 40)
    @Builder.Default
    private VocabularyDataSource dataSource = VocabularyDataSource.IMPORT_JSON;

    /** Whether this phrasal verb is recommended by AI curation */
    @Column(name = "is_recommended", nullable = false)
    @Builder.Default
    private Boolean isRecommended = false;

    /** Vietnamese explanation of usage context */
    @Column(name = "usage_context_vn", columnDefinition = "TEXT")
    private String usageContextVn;
}
