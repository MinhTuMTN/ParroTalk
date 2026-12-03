package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parrotalk.backend.dto.lookup.PromptSenseInput;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CollocationItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedSenseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.WordMeaningItem;
import com.parrotalk.backend.service.VocabularyCurationGuardrailService.SanitizedRelations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VocabularyCurationGuardrailServiceTest {

    private VocabularyCurationGuardrailService service;

    @BeforeEach
    void setUp() {
        service = new VocabularyCurationGuardrailService();
    }

    @Test
    void cleanDisplayText_RemovesSpacesBeforePunctuation() {
        String raw = "a person , especially a child at school , who is being taught";

        String cleaned = service.cleanDisplayText(raw);

        assertThat(cleaned).isEqualTo("a person, especially a child at school, who is being taught");
        assertThat(service.cleanDisplayText(null)).isNull();
        assertThat(service.cleanDisplayText("  ( example )  with   spaces ; ok ?  "))
                .isEqualTo("(example) with spaces; ok?");
        assertThat(service.cleanDisplayText("a term [ formal ] ( UK )"))
                .isEqualTo("a term [formal] (UK)");
    }

    @Test
    void detectDuplicateHints_MatchesSchoolPupilDuplicate_PreservesArtPupil() {
        List<PromptSenseInput> senses = List.of(
                sense(0, "noun", "A2", "a person , especially a child at school , who is being taught"),
                sense(1, "noun", null, "a person who is taught artistic, musical, or similar skills by an expert"),
                sense(2, "noun", null, "the small black round area in the centre of the eye"),
                sense(3, "noun", null, "a child or young person who is being taught at school"),
                sense(4, "noun", null, "the small black round area in the center of the eye")
        );

        Map<Integer, Integer> dups = service.detectDuplicateHints(senses);

        assertThat(dups)
                .containsEntry(3, 0)
                .containsEntry(4, 2)
                .doesNotContainKey(0)
                .doesNotContainKey(1)
                .doesNotContainKey(2);
    }

    @Test
    void detectDuplicateHints_RespectsPartOfSpeechAndResolvesRootsWithoutChains() {
        List<PromptSenseInput> senses = List.of(
                sense(0, "noun", null, "a written or printed work consisting of pages glued together"),
                sense(1, "verb", null, "a written or printed work consisting of pages glued together"),
                sense(2, "noun", "A1", "a written or printed work consisting of pages glued together"),
                sense(3, "noun", null, "a written or printed work consisting of pages glued together")
        );

        Map<Integer, Integer> dups = service.detectDuplicateHints(senses);

        // Sense 2 has cefrLevel "A1" so it is canonical for the noun cluster (0, 2, 3); verb (1) is distinct.
        assertThat(dups)
                .containsEntry(0, 2)
                .containsEntry(3, 2)
                .doesNotContainKey(1)
                .doesNotContainKey(2);
    }

    @Test
    void sanitizeRelations_RemovesSelfReferenceContradictionsAndInvalidCollocations() {
        CuratedSenseItem item = CuratedSenseItem.builder()
                .synonyms(List.of(
                        new WordMeaningItem(" pupil ", "học sinh"),
                        new WordMeaningItem(" student ", " sinh viên "),
                        new WordMeaningItem("Student", "trùng lặp"),
                        new WordMeaningItem("rival", "đối thủ")
                ))
                .antonyms(List.of(
                        new WordMeaningItem("RIVAL", "đối thủ"),
                        new WordMeaningItem(" teacher ", " giáo viên ")
                ))
                .relatedWords(List.of(
                        new WordMeaningItem("student", "học viên"),
                        new WordMeaningItem(" pupil ", "học sinh"),
                        new WordMeaningItem(" classroom ", " lớp học "),
                        new WordMeaningItem("   ", "blank")
                ))
                .collocations(List.of(
                        new CollocationItem("pupil", "từ đơn"),
                        new CollocationItem(" one ", "một từ"),
                        new CollocationItem("  bright pupil ", " học sinh giỏi "),
                        new CollocationItem("Bright Pupil", "trùng"),
                        new CollocationItem("a very bright young school pupil today", "quá bảy từ rồi")
                ))
                .build();

        SanitizedRelations sanitized = service.sanitizeRelations("pupil", item);

        assertThat(sanitized.synonyms())
                .containsExactly(new WordMeaningItem("student", "sinh viên"));
        assertThat(sanitized.antonyms())
                .containsExactly(new WordMeaningItem("teacher", "giáo viên"));
        assertThat(sanitized.relatedWords())
                .containsExactly(new WordMeaningItem("classroom", "lớp học"));
        assertThat(sanitized.collocations())
                .containsExactly(new CollocationItem("bright pupil", "học sinh giỏi"));
    }

    @Test
    void sanitizeRelations_DistinguishesNullFromEmptyList() {
        CuratedSenseItem item = CuratedSenseItem.builder()
                .synonyms(null)
                .antonyms(List.of())
                .relatedWords(List.of())
                .collocations(null)
                .build();

        SanitizedRelations sanitized = service.sanitizeRelations("pupil", item);

        assertThat(sanitized.synonyms()).isNull();
        assertThat(sanitized.antonyms()).isNotNull().isEmpty();
        assertThat(sanitized.relatedWords()).isNotNull().isEmpty();
        assertThat(sanitized.collocations()).isNull();
        assertThat(service.sanitizeRelations("pupil", null))
                .isEqualTo(new SanitizedRelations(null, null, null, null));
    }

    @Test
    void sanitizeRelations_DropsThreeWayContradictionAndCollapsesCollocationWhitespace() {
        CuratedSenseItem item = CuratedSenseItem.builder()
                .synonyms(List.of(new WordMeaningItem("rival", "đối thủ"), new WordMeaningItem("student", "học sinh")))
                .antonyms(List.of(new WordMeaningItem("rival", "đối thủ")))
                .relatedWords(List.of(new WordMeaningItem("rival", "đối thủ"), new WordMeaningItem("peer", "bạn đồng trang lứa")))
                .collocations(List.of(
                        new CollocationItem("school  pupil", "học sinh"),
                        new CollocationItem("school pupil", "trùng lặp")
                ))
                .build();

        SanitizedRelations sanitized = service.sanitizeRelations("pupil", item);

        assertThat(sanitized.synonyms()).containsExactly(new WordMeaningItem("student", "học sinh"));
        assertThat(sanitized.antonyms()).isEmpty();
        assertThat(sanitized.relatedWords()).containsExactly(new WordMeaningItem("peer", "bạn đồng trang lứa"));
        assertThat(sanitized.collocations()).containsExactly(new CollocationItem("school pupil", "học sinh"));
    }

    @Test
    void detectExactDuplicateHints_MatchesExactNormalizedUkUsOnly_IgnoresParaphrases() {
        List<PromptSenseInput> senses = List.of(
                sense(0, "noun", "A2", "the small black round area in the centre of the eye"),
                sense(1, "noun", null, "the small black round area in the center of the eye"),
                sense(2, "noun", null, "a child or young person who is being taught at school"),
                sense(3, "noun", null, "a person , especially a child at school , who is being taught")
        );

        Map<Integer, Integer> exactDups = service.detectExactDuplicateHints(senses);

        assertThat(exactDups).containsEntry(1, 0);
        assertThat(exactDups).doesNotContainKey(2);
        assertThat(exactDups).doesNotContainKey(3);
    }

    private static PromptSenseInput sense(int index, String pos, String cefrLevel, String definitionEn) {
        return new PromptSenseInput(
                index,
                pos,
                cefrLevel,
                definitionEn,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null
        );
    }
}
