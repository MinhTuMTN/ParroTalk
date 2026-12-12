package com.parrotalk.backend.service.reading;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.dto.reading.ReadingDiagramAssetDto;
import com.parrotalk.backend.exception.ParroTalkException;
import lombok.Builder;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Extracts readable text, markdown-formatted tables, embedded diagram images,
 * and JPEG-rendered scanned pages from uploaded PDF, DOCX, and TXT reading files.
 *
 * @author MinhTuMTN
 */
@Component
@Slf4j
public class ReadingDocumentExtractor {

    /** Maximum number of PDF pages accepted for extraction */
    private static final int MAX_PDF_PAGES = 30;

    /** Maximum number of low-text PDF pages rendered for multimodal vision OCR */
    private static final int MAX_SCANNED_PAGES_FOR_VISION = 12;

    /** Minimum non-whitespace character count to treat a PDF page as digital text */
    private static final int MIN_DIGITAL_CHARS_PER_PAGE = 80;

    /** DPI used when rendering scanned PDF pages */
    private static final float SCANNED_PDF_DPI = 140f;

    /** Maximum pixel width/height for rendered scanned page JPEGs */
    private static final int MAX_RENDERED_DIMENSION = 1400;

    /** JPEG compression quality for scanned page images */
    private static final float JPEG_QUALITY = 0.78f;

    /** Maximum number of embedded diagram images extracted from a DOCX file */
    private static final int MAX_EMBEDDED_IMAGES = 4;

    /** Minimum byte size to filter out tiny decorative icons */
    private static final int MIN_IMAGE_BYTES = 1500;

    /** Maximum byte size for an individual embedded diagram image */
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    /** Maximum allowed upload size (25 MB) */
    private static final long MAX_UPLOAD_BYTES = 25L * 1024L * 1024L;

    /** Matches paragraphs that already begin with an explicit item number like "1." or "1)" */
    private static final Pattern EXPLICIT_LIST_NUMBER = Pattern.compile("^\\d+[.)]");

    /**
     * Container holding extracted text, scanned page JPEGs, and embedded diagram assets.
     *
     * @author MinhTuMTN
     */
    @Value
    @Builder
    public static class ExtractedDocument {
        /** Normalized extracted text content */
        String text;

        /** JPEG byte arrays for scanned PDF pages requiring vision OCR */
        List<byte[]> scannedPageJpegs;

        /** Embedded diagram images extracted from the document */
        List<ReadingDiagramAssetDto> embeddedImages;

        /** Detected upload source type */
        ReadingSourceType sourceType;

        /** Original uploaded file name */
        String originalFilename;
    }

    /**
     * Extracts text and visual assets from an uploaded PDF, DOCX, or plain-text file.
     *
     * @param file uploaded multipart file
     * @return extracted document payload
     */
    public ExtractedDocument extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ParroTalkException(
                    "Uploaded file exceeds the 25MB limit.",
                    ErrorCode.READING_FILE_UNSUPPORTED.name(),
                    HttpStatus.BAD_REQUEST);
        }

        String originalName = StringUtils.defaultIfBlank(file.getOriginalFilename(), "reading-test");
        ReadingSourceType sourceType = ReadingSourceType.fromUpload(originalName, file.getContentType())
                .orElseThrow(() -> new ParroTalkException(ErrorCode.READING_FILE_UNSUPPORTED));

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ParroTalkException(
                    "Failed to read uploaded file.",
                    ErrorCode.READING_EMPTY_CONTENT.name(),
                    HttpStatus.BAD_REQUEST);
        }

        return switch (sourceType) {
            case PDF_UPLOAD -> extractPdf(bytes, originalName);
            case DOCX_UPLOAD -> extractDocx(bytes, originalName);
            case TXT_UPLOAD -> extractPlainText(
                    new String(bytes, StandardCharsets.UTF_8), ReadingSourceType.TXT_UPLOAD, originalName);
            default -> throw new ParroTalkException(ErrorCode.READING_FILE_UNSUPPORTED);
        };
    }

    /**
     * Normalizes pasted or plain-text reading content into an {@link ExtractedDocument}.
     *
     * @param rawText    raw text input
     * @param sourceType source type classification
     * @param filename   optional source filename
     * @return extracted document payload
     */
    public ExtractedDocument extractPlainText(String rawText, ReadingSourceType sourceType, String filename) {
        String normalized = normalizeText(rawText);
        if (StringUtils.isBlank(normalized)) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }
        return ExtractedDocument.builder()
                .text(normalized)
                .scannedPageJpegs(List.of())
                .embeddedImages(List.of())
                .sourceType(sourceType)
                .originalFilename(filename)
                .build();
    }

    /**
     * Parses a DOCX document into normalized text, markdown tables, and embedded diagram assets.
     *
     * @param bytes    DOCX file bytes
     * @param filename original filename for logging
     * @return extracted document payload
     */
    private ExtractedDocument extractDocx(byte[] bytes, String filename) {
        String rawText;
        List<ReadingDiagramAssetDto> images;

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            // 1. Extract body text (paragraphs + markdown tables) in original reading order
            rawText = extractDocxBodyText(doc);
            // 2. Extract qualifying embedded images (diagrams/charts) as base64 data URLs
            images = extractDocxDiagrams(doc);
        } catch (IOException e) {
            log.warn("Failed to parse DOCX file {}: {}", filename, e.getMessage());
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }

        String normalized = normalizeText(rawText);
        if (StringUtils.isBlank(normalized)) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }

        return ExtractedDocument.builder()
                .text(normalized)
                .scannedPageJpegs(List.of())
                .embeddedImages(images)
                .sourceType(ReadingSourceType.DOCX_UPLOAD)
                .originalFilename(filename)
                .build();
    }

    /**
     * Walks all DOCX body elements in document order so paragraphs and tables stay interleaved.
     *
     * @param doc opened Word document
     * @return combined raw text with Markdown-formatted tables
     */
    private String extractDocxBodyText(XWPFDocument doc) {
        StringBuilder sb = new StringBuilder();
        for (IBodyElement element : doc.getBodyElements()) {
            if (element instanceof XWPFParagraph paragraph) {
                appendDocxParagraph(sb, paragraph);
            } else if (element instanceof XWPFTable table) {
                appendMarkdownTable(sb, table);
            }
        }
        return sb.toString();
    }

    /**
     * Appends a single DOCX paragraph, preserving blank-line breaks and Word list bullets.
     *
     * @param sb        target text buffer
     * @param paragraph Word paragraph to append
     */
    private void appendDocxParagraph(StringBuilder sb, XWPFParagraph paragraph) {
        String trimmed = StringUtils.stripToEmpty(paragraph.getText());
        if (trimmed.isEmpty()) {
            // Keep a single blank line between blocks without duplicating trailing newlines
            if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                sb.append(StringUtils.LF);
            }
            return;
        }

        // Word list items store bullets/numbering in XML (numFmt) rather than paragraph text.
        // Prefix with "- " unless the text already starts with an explicit number like "1." or "1)".
        boolean isWordListItem = StringUtils.isNotBlank(paragraph.getNumFmt());
        if (isWordListItem && !EXPLICIT_LIST_NUMBER.matcher(trimmed).lookingAt()) {
            sb.append("- ");
        }
        sb.append(trimmed).append(StringUtils.LF);
    }

    /**
     * Extracts up to {@link #MAX_EMBEDDED_IMAGES} diagram images from a DOCX file,
     * skipping tiny decorative icons, oversized files, and unsupported image formats.
     *
     * @param doc opened Word document
     * @return list of embedded diagram assets encoded as base64 data URLs
     */
    private List<ReadingDiagramAssetDto> extractDocxDiagrams(XWPFDocument doc) {
        List<ReadingDiagramAssetDto> images = new ArrayList<>();
        for (XWPFPictureData pic : doc.getAllPictures()) {
            if (images.size() >= MAX_EMBEDDED_IMAGES) {
                break;
            }

            byte[] imgBytes = pic.getData();
            if (imgBytes == null || imgBytes.length < MIN_IMAGE_BYTES || imgBytes.length > MAX_IMAGE_BYTES) {
                continue;
            }

            String mime = resolvePictureMimeType(pic.suggestFileExtension());
            if (mime == null) {
                continue;
            }

            int diagramNumber = images.size() + 1;
            String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(imgBytes);
            images.add(ReadingDiagramAssetDto.builder()
                    .id("diagram-" + diagramNumber)
                    .caption("Uploaded Diagram " + diagramNumber)
                    .imageDataUrl(dataUrl)
                    .build());
        }
        return images;
    }

    /**
     * Extracts per-page digital text from a PDF and renders low-text pages as JPEGs for vision OCR.
     *
     * @param bytes    PDF file bytes
     * @param filename original filename for logging
     * @return extracted document payload
     */
    private ExtractedDocument extractPdf(byte[] bytes, String filename) {
        StringBuilder textBuilder = new StringBuilder();
        List<byte[]> scannedJpegs = new ArrayList<>();

        try (PDDocument document = PDDocument.load(bytes)) {
            // 1. Validate encryption and page count bounds before extracting content
            validatePdfDocument(document);

            // 2. Sort text by visual coordinates so multi-column IELTS passages read in order
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            PDFRenderer renderer = new PDFRenderer(document);

            // 3. Process each page (1-based for PDFTextStripper, 0-based for PDFRenderer)
            int totalPages = document.getNumberOfPages();
            for (int page = 1; page <= totalPages; page++) {
                extractPdfPage(document, stripper, renderer, page, textBuilder, scannedJpegs);
            }
        } catch (ParroTalkException e) {
            throw e;
        } catch (IOException e) {
            log.warn("Failed to parse PDF file {}: {}", filename, e.getMessage());
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }

        String normalized = normalizeText(textBuilder.toString());
        if (StringUtils.isBlank(normalized) && scannedJpegs.isEmpty()) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }

        return ExtractedDocument.builder()
                .text(normalized)
                .scannedPageJpegs(scannedJpegs)
                .embeddedImages(List.of())
                .sourceType(ReadingSourceType.PDF_UPLOAD)
                .originalFilename(filename)
                .build();
    }

    /**
     * Validates that a loaded PDF is unencrypted and within the supported page count range.
     *
     * @param document loaded PDF document
     */
    private void validatePdfDocument(PDDocument document) {
        if (document.isEncrypted()) {
            throw new ParroTalkException(
                    "Password-protected PDF files are not supported.",
                    ErrorCode.READING_EMPTY_CONTENT.name(),
                    HttpStatus.BAD_REQUEST);
        }

        int totalPages = document.getNumberOfPages();
        if (totalPages <= 0) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }
        if (totalPages > MAX_PDF_PAGES) {
            throw new ParroTalkException(
                    "PDF exceeds maximum supported page count (" + MAX_PDF_PAGES + " pages).",
                    ErrorCode.READING_FILE_UNSUPPORTED.name(),
                    HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Extracts text from a single 1-based PDF page. Pages with fewer than
     * {@link #MIN_DIGITAL_CHARS_PER_PAGE} non-whitespace characters are treated as scanned pages
     * and rendered to compact JPEG images (up to {@link #MAX_SCANNED_PAGES_FOR_VISION}) for vision OCR.
     *
     * @param document     loaded PDF document
     * @param stripper     configured PDF text stripper
     * @param renderer     PDF page renderer for scanned-page fallback
     * @param pageNumber   1-based page number
     * @param textBuilder  accumulator for extracted digital/partial text
     * @param scannedJpegs accumulator for rendered scanned-page JPEGs
     * @throws IOException if PDF text extraction or image rendering fails
     */
    private void extractPdfPage(
            PDDocument document,
            PDFTextStripper stripper,
            PDFRenderer renderer,
            int pageNumber,
            StringBuilder textBuilder,
            List<byte[]> scannedJpegs) throws IOException {
        stripper.setStartPage(pageNumber);
        stripper.setEndPage(pageNumber);
        String pageText = StringUtils.defaultString(stripper.getText(document));

        // Digital page: enough selectable text, no vision OCR needed
        if (hasAtLeastNonWhitespace(pageText, MIN_DIGITAL_CHARS_PER_PAGE)) {
            textBuilder.append("--- PAGE ").append(pageNumber).append(" ---\n")
                    .append(pageText.trim())
                    .append("\n\n");
            return;
        }

        // Low-text / scanned page: keep any partial text and render page image for vision OCR
        if (StringUtils.isNotBlank(pageText)) {
            textBuilder.append("--- PAGE ").append(pageNumber).append(" (partial text) ---\n")
                    .append(pageText.trim())
                    .append("\n\n");
        }
        if (scannedJpegs.size() < MAX_SCANNED_PAGES_FOR_VISION) {
            // PDFRenderer uses 0-based page index
            BufferedImage rendered = renderer.renderImageWithDPI(pageNumber - 1, SCANNED_PDF_DPI, ImageType.RGB);
            byte[] jpeg = encodeCompactJpeg(rendered);
            if (jpeg.length > 0) {
                scannedJpegs.add(jpeg);
            }
        }
    }

    /**
     * Appends an {@link XWPFTable} as a GitHub-flavored Markdown table to the output buffer.
     *
     * @param sb    target string builder
     * @param table Word table to serialize
     */
    private void appendMarkdownTable(StringBuilder sb, XWPFTable table) {
        List<XWPFTableRow> rows = table.getRows();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        sb.append("\n");
        for (int r = 0; r < rows.size(); r++) {
            List<XWPFTableCell> cells = rows.get(r).getTableCells();
            if (cells == null || cells.isEmpty()) {
                continue;
            }
            sb.append("| ");
            for (int c = 0; c < cells.size(); c++) {
                String cellText = StringUtils.defaultString(cells.get(c).getText())
                        .replace("\r\n", " ")
                        .replace("\n", " ")
                        .replace("|", "/")
                        .replaceAll("\\s+", " ")
                        .trim();
                sb.append(cellText);
                sb.append(c < cells.size() - 1 ? " | " : " |");
            }
            sb.append("\n");
            if (r == 0 && rows.size() > 1) {
                sb.append("|");
                for (int c = 0; c < cells.size(); c++) {
                    sb.append(" --- |");
                }
                sb.append("\n");
            }
        }
        sb.append("\n");
    }

    /**
     * Resolves a supported image MIME type from a file extension.
     *
     * @param extension image file extension
     * @return MIME type string, or {@code null} if unsupported
     */
    private static String resolvePictureMimeType(String extension) {
        if (extension == null) {
            return null;
        }
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            default -> null;
        };
    }

    /**
     * Scales down and compresses a rendered page image into a compact JPEG byte array.
     *
     * @param source rendered page image
     * @return compressed JPEG bytes
     * @throws IOException if image encoding fails
     */
    private static byte[] encodeCompactJpeg(BufferedImage source) throws IOException {
        BufferedImage scaled = scaleDownIfNeeded(source);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(scaled, "jpeg", out);
            return out.toByteArray();
        }
        ImageWriter writer = writers.next();
        try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(scaled, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    /**
     * Resizes an image proportionally so its largest dimension does not exceed {@link #MAX_RENDERED_DIMENSION}.
     *
     * @param image source buffered image
     * @return original image if within bounds, or scaled copy
     */
    private static BufferedImage scaleDownIfNeeded(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int maxDim = Math.max(width, height);
        if (maxDim <= MAX_RENDERED_DIMENSION) {
            return image;
        }
        double scale = (double) MAX_RENDERED_DIMENSION / maxDim;
        int newW = Math.max(1, (int) Math.round(width * scale));
        int newH = Math.max(1, (int) Math.round(height * scale));
        BufferedImage resized = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = resized.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, newW, newH, null);
        } finally {
            g.dispose();
        }
        return resized;
    }

    /**
     * Checks whether {@code text} contains at least {@code minChars} non-whitespace characters,
     * stopping early as soon as the threshold is reached.
     *
     * @param text     input text
     * @param minChars minimum required non-whitespace character count
     * @return {@code true} if the threshold is met
     */
    private static boolean hasAtLeastNonWhitespace(String text, int minChars) {
        if (text == null || minChars <= 0) {
            return minChars <= 0;
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isWhitespace(text.charAt(i)) && ++count >= minChars) {
                return true;
            }
        }
        return false;
    }

    /**
     * Normalizes line endings, strips null bytes, and collapses excessive blank lines.
     *
     * <p>Example:
     * <pre>{@code
     * Input:  "  Line 1\u0000\r\n\r\n\r\nLine 2\rLine 3  "
     * Output: "Line 1\n\nLine 2\nLine 3"
     * }</pre>
     *
     * @param raw raw text string
     * @return cleaned text
     */
    private static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replace("\u0000", "")        // Strip null bytes (PostgreSQL rejects \u0000 in TEXT columns)
                .replace("\r\n", "\n")        // Windows CRLF -> Unix LF
                .replace("\r", "\n")          // Legacy Mac CR -> Unix LF
                .replaceAll("\n{3,}", "\n\n") // Collapse 3+ consecutive newlines into a single blank line
                .trim();                      // Remove leading/trailing whitespace
    }
}
