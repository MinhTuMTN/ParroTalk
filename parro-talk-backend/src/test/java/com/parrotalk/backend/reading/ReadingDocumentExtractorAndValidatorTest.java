package com.parrotalk.backend.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingParagraphDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingTableDto;
import com.parrotalk.backend.service.reading.ReadingDocumentExtractor;
import com.parrotalk.backend.service.reading.ReadingParsedStructureValidator;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ReadingDocumentExtractor} and {@link ReadingParsedStructureValidator}.
 *
 * @author MinhTuMTN
 */
class ReadingDocumentExtractorAndValidatorTest {

    /** Document extractor instance under test */
    private final ReadingDocumentExtractor extractor = new ReadingDocumentExtractor();

    /** Structure validator instance under test */
    private final ReadingParsedStructureValidator validator = new ReadingParsedStructureValidator();

    /**
     * Verifies digital PDF text extraction without triggering scanned-page JPEG rendering.
     *
     * @throws Exception if PDF generation fails
     */
    @Test
    void extractsTextFromDigitalPdfWithoutTriggeringVisionFallback() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(50, 720);
                cs.showText("IELTS Academic Reading Passage 1: Urban Ecology and Pollinator Corridors.");
                cs.newLineAtOffset(0, -24);
                cs.showText("Researchers across twelve European cities mapped wild bee foraging routes across rooftops.");
                cs.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extract(
                new MockMultipartFile("file", "sample.pdf", "application/pdf", pdfBytes));
        assertThat(extracted.getText()).contains("Urban Ecology and Pollinator Corridors");
        assertThat(extracted.getScannedPageJpegs()).isEmpty();
    }

    /**
     * Verifies low-text PDF pages are rendered to JPEG for multimodal vision OCR.
     *
     * @throws Exception if PDF generation fails
     */
    @Test
    void rendersScannedImageOnlyPdfPageToJpegForVisionOcr() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage()); // blank/image-only page with < 80 chars triggers Vision rendering
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extract(
                new MockMultipartFile("file", "scanned.pdf", "application/pdf", pdfBytes));
        assertThat(extracted.getScannedPageJpegs()).hasSize(1);
        assertThat(extracted.getScannedPageJpegs().get(0).length).isGreaterThan(500);
    }

    /**
     * Verifies paragraph and Markdown table extraction from DOCX bytes.
     *
     * @throws Exception if DOCX generation fails
     */
    @Test
    void extractsParagraphsAndMarkdownTablesFromDocx() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            p.createRun().setText("Passage 1: Industrial Robotics");

            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("Year");
            table.getRow(0).getCell(1).setText("Milestone");
            table.getRow(1).getCell(0).setText("1961");
            table.getRow(1).getCell(1).setText("First (1) ____ arm deployed");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.write(out);
            docxBytes = out.toByteArray();
        }

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extract(
                new MockMultipartFile("file", "test.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docxBytes));
        assertThat(extracted.getText()).contains("Industrial Robotics");
        assertThat(extracted.getText()).contains("| Year | Milestone |");
        assertThat(extracted.getText()).contains("| 1961 | First (1) ____ arm deployed |");
    }

    /**
     * Verifies inline blank normalization, table-blank synthesis, and deterministic answer key parsing.
     */
    @Test
    void normalizesInlineBlankFormatsAndParsesDeterministicAnswerKey() {
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("The (7) ____ collects [8] ___ and 9. ..... data."))
                .isEqualTo("The {{7}} collects {{8}} and {{9}} data.");

        ReadingPassageDto passage = ReadingPassageDto.builder()
                .passageNumber(1)
                .title("Test Passage")
                .paragraphs(List.of(
                        ReadingParagraphDto.builder().id("A").label("A").text("Paragraph A text.").build(),
                        ReadingParagraphDto.builder().id("B").label("B").text("Paragraph B text.").build()
                ))
                .build();

        ReadingQuestionGroupDto tableGroup = ReadingQuestionGroupDto.builder()
                .passageNumber(1)
                .questionType(ReadingQuestionType.TABLE_COMPLETION)
                .wordLimitInstruction("NO MORE THAN TWO WORDS")
                .tableData(ReadingTableDto.builder()
                        .headers(List.of("Item", "Detail"))
                        .rows(List.of(List.of("Sensor", "Measures (1) ____ accurately")))
                        .build())
                .questions(List.of(ReadingQuestionItemDto.builder().questionNumber(1).prompt("Detail").build()))
                .build();

        ReadingQuestionGroupDto infoGroup = ReadingQuestionGroupDto.builder()
                .passageNumber(1)
                .questionType(ReadingQuestionType.MATCHING_INFORMATION)
                .questions(List.of(ReadingQuestionItemDto.builder().questionNumber(2).prompt("Info").build()))
                .build();

        var normalized = validator.normalize(
                null, ReadingTestType.ACADEMIC, List.of(passage), List.of(tableGroup, infoGroup), List.of(), List.of());

        assertThat(normalized.getAnswerSource()).isEqualTo(ReadingAnswerSource.MISSING);
        assertThat(normalized.getQuestionGroups().get(0).getTableData().getRows().get(0).get(1))
                .isEqualTo("Measures {{1}} accurately");
        assertThat(normalized.getQuestionGroups().get(0).getQuestions().get(0).getWordLimit()).isEqualTo(2);
        // MATCHING_INFORMATION auto-populates A, B from passage paragraphs
        assertThat(normalized.getQuestionGroups().get(1).getSharedOptions())
                .extracting("key")
                .containsExactly("A", "B");

        String rawKeys = """
                1. (the) pressure gauge
                2) B
                3-4: C, E
                """;
        List<ReadingAnswerSpecDto> parsedKeys =
                validator.tryParseDeterministicAnswerKey(rawKeys, Set.of(1, 2, 3, 4));
        assertThat(parsedKeys).hasSize(4);
        assertThat(parsedKeys.get(0).getAcceptableAnswers()).contains("the pressure gauge", "pressure gauge");
        assertThat(parsedKeys.get(2).getCorrectAnswer()).isEqualTo("C");
        assertThat(parsedKeys.get(3).getCorrectAnswer()).isEqualTo("E");
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("The 100... years before (7) ____"))
                .isEqualTo("The 100... years before {{7}}");

        ReadingQuestionGroupDto omittedTableQuestions = ReadingQuestionGroupDto.builder()
                .passageNumber(1)
                .questionType(ReadingQuestionType.TABLE_COMPLETION)
                .wordLimitInstruction("ONE WORD ONLY")
                .tableData(ReadingTableDto.builder()
                        .headers(List.of("Stage", "Outcome"))
                        .rows(List.of(List.of("Phase 1", "Reduces (3) ____"), List.of("Phase 2", "Stores {{4}}")))
                        .build())
                .questions(List.of())
                .build();

        var tableSynth = validator.normalize(
                "Table Synthesis Test",
                ReadingTestType.ACADEMIC,
                List.of(passage),
                List.of(omittedTableQuestions),
                List.of(ReadingAnswerSpecDto.builder().questionNumber(3).correctAnswer("waste").build()),
                List.of());
        assertThat(tableSynth.getTotalQuestions()).isEqualTo(2);
        assertThat(tableSynth.getQuestionGroups().get(0).getQuestions())
                .extracting("questionNumber")
                .containsExactly(3, 4);
    }

    /**
     * Verifies regex edge cases for inline blank canonicalization and deterministic answer key parsing.
     */
    @Test
    void handlesRegexEdgeCasesForBlanksAndAnswerKeys() {
        // Bracket blank without dots preserves trailing space
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("The [1] is blue"))
                .isEqualTo("The {{1}} is blue");
        // Single Unicode ellipsis character (Word auto-replace for "...")
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("(2) \u2026 and 3. \u2026"))
                .isEqualTo("{{2}} and {{3}}");
        // Underscore-wrapped parenthetical blank leaves no stray underscores
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("Value is ___ (4) ___ here"))
                .isEqualTo("Value is {{4}} here");
        // Decimal number followed by ellipsis is not treated as a blank
        assertThat(ReadingParsedStructureValidator.normalizeInlineBlanks("Version 1.5... was released"))
                .isEqualTo("Version 1.5... was released");

        // En-dash, tab/multi-space separators, negative numbers, "and" in range values, and non-matching range fallthrough
        String edgeAnswerKeys = """
                1 \u2013 TRUE
                2\tFALSE
                3   NOT GIVEN
                4. -5
                5-6. B and E
                7-8. B, C, D
                9/10. A, D
                """;
        List<ReadingAnswerSpecDto> parsed =
                validator.tryParseDeterministicAnswerKey(edgeAnswerKeys, Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
        assertThat(parsed).extracting(ReadingAnswerSpecDto::getQuestionNumber)
                .containsExactly(1, 2, 3, 4, 5, 6, 9, 10);
        assertThat(parsed).extracting(ReadingAnswerSpecDto::getCorrectAnswer)
                .containsExactly("TRUE", "FALSE", "NOT GIVEN", "-5", "B", "E", "A", "D");
    }
}
