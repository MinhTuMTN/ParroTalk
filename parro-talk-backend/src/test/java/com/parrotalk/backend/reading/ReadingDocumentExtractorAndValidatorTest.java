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

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReadingDocumentExtractorAndValidatorTest {

    private final ReadingDocumentExtractor extractor = new ReadingDocumentExtractor();
    private final ReadingParsedStructureValidator validator = new ReadingParsedStructureValidator();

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

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extractPdfBytes(pdfBytes, "sample.pdf");
        assertThat(extracted.getText()).contains("Urban Ecology and Pollinator Corridors");
        assertThat(extracted.getScannedPageJpegs()).isEmpty();
    }

    @Test
    void rendersScannedImageOnlyPdfPageToJpegForVisionOcr() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage()); // blank/image-only page with < 80 chars triggers Vision rendering
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extractPdfBytes(pdfBytes, "scanned.pdf");
        assertThat(extracted.getScannedPageJpegs()).hasSize(1);
        assertThat(extracted.getScannedPageJpegs().get(0).length).isGreaterThan(500);
    }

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

        ReadingDocumentExtractor.ExtractedDocument extracted = extractor.extractDocxBytes(docxBytes, "test.docx");
        assertThat(extracted.getText()).contains("Industrial Robotics");
        assertThat(extracted.getText()).contains("| Year | Milestone |");
        assertThat(extracted.getText()).contains("| 1961 | First (1) ____ arm deployed |");
    }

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
}
