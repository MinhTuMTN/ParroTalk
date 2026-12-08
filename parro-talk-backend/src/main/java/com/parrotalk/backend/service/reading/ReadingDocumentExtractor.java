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

/**
 * Extracts readable text, markdown-formatted tables, embedded diagram images,
 * and JPEG-rendered scanned pages from uploaded PDF, DOCX, and TXT reading files.
 */
@Component
@Slf4j
public class ReadingDocumentExtractor {

    private static final int MAX_PDF_PAGES = 30;
    private static final int MAX_SCANNED_PAGES_FOR_VISION = 12;
    private static final int MIN_DIGITAL_CHARS_PER_PAGE = 80;
    private static final float SCANNED_PDF_DPI = 140f;
    private static final int MAX_RENDERED_DIMENSION = 1400;
    private static final float JPEG_QUALITY = 0.78f;
    private static final int MAX_EMBEDDED_IMAGES = 4;
    private static final int MIN_IMAGE_BYTES = 1500;
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private static final long MAX_UPLOAD_BYTES = 25L * 1024L * 1024L;

    @Value
    @Builder
    public static class ExtractedDocument {
        String text;
        List<byte[]> scannedPageJpegs;
        List<ReadingDiagramAssetDto> embeddedImages;
        ReadingSourceType sourceType;
        String originalFilename;
    }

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

        String originalName = StringUtils.defaultString(file.getOriginalFilename(), "reading-test");
        String lowerName = originalName.toLowerCase(Locale.ROOT);
        String contentType = StringUtils.defaultString(file.getContentType()).toLowerCase(Locale.ROOT);

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ParroTalkException(
                    "Failed to read uploaded file.",
                    ErrorCode.READING_EMPTY_CONTENT.name(),
                    HttpStatus.BAD_REQUEST);
        }

        if (lowerName.endsWith(".pdf") || contentType.contains("pdf")) {
            return extractPdf(bytes, originalName);
        }
        if (lowerName.endsWith(".docx") || contentType.contains("wordprocessingml")) {
            return extractDocx(bytes, originalName);
        }
        if (lowerName.endsWith(".txt") || lowerName.endsWith(".md") || contentType.startsWith("text/")) {
            return extractPlainText(new String(bytes, StandardCharsets.UTF_8), ReadingSourceType.TXT_UPLOAD, originalName);
        }

        throw new ParroTalkException(ErrorCode.READING_FILE_UNSUPPORTED);
    }

    public ExtractedDocument extractPlainText(String rawText, ReadingSourceType sourceType, String filename) {
        String normalized = normalizeText(rawText);
        if (StringUtils.isBlank(normalized)) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }
        return ExtractedDocument.builder()
                .text(normalized)
                .scannedPageJpegs(List.of())
                .embeddedImages(List.of())
                .sourceType(sourceType != null ? sourceType : ReadingSourceType.TEXT_PASTE)
                .originalFilename(filename)
                .build();
    }

    public ExtractedDocument extractDocxBytes(byte[] bytes, String filename) {
        return extractDocx(bytes, filename);
    }

    public ExtractedDocument extractPdfBytes(byte[] bytes, String filename) {
        return extractPdf(bytes, filename);
    }

    private ExtractedDocument extractDocx(byte[] bytes, String filename) {
        StringBuilder sb = new StringBuilder();
        List<ReadingDiagramAssetDto> images = new ArrayList<>();

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = paragraph.getText();
                    if (StringUtils.isNotBlank(text)) {
                        String numFmt = paragraph.getNumFmt();
                        if (StringUtils.isNotBlank(numFmt) && !text.trim().matches("^\\d+[.)].*")) {
                            sb.append("- ").append(text.trim()).append("\n");
                        } else {
                            sb.append(text.trim()).append("\n");
                        }
                    } else if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                        sb.append("\n");
                    }
                } else if (element instanceof XWPFTable table) {
                    appendMarkdownTable(sb, table);
                }
            }

            int imageIdx = 1;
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
                String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(imgBytes);
                images.add(ReadingDiagramAssetDto.builder()
                        .id("diagram-" + imageIdx)
                        .caption("Uploaded Diagram " + imageIdx)
                        .imageDataUrl(dataUrl)
                        .build());
                imageIdx++;
            }
        } catch (IOException e) {
            log.warn("Failed to parse DOCX file {}: {}", filename, e.getMessage());
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }

        String normalized = normalizeText(sb.toString());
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

    private ExtractedDocument extractPdf(byte[] bytes, String filename) {
        StringBuilder textBuilder = new StringBuilder();
        List<byte[]> scannedJpegs = new ArrayList<>();

        try (PDDocument document = PDDocument.load(bytes)) {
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

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            PDFRenderer renderer = new PDFRenderer(document);

            for (int page = 1; page <= totalPages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = StringUtils.defaultString(stripper.getText(document));
                int nonWhitespaceCount = countNonWhitespace(pageText);

                if (nonWhitespaceCount >= MIN_DIGITAL_CHARS_PER_PAGE) {
                    textBuilder.append("--- PAGE ").append(page).append(" ---\n")
                            .append(pageText.trim())
                            .append("\n\n");
                } else {
                    if (StringUtils.isNotBlank(pageText)) {
                        textBuilder.append("--- PAGE ").append(page).append(" (partial text) ---\n")
                                .append(pageText.trim())
                                .append("\n\n");
                    }
                    if (scannedJpegs.size() < MAX_SCANNED_PAGES_FOR_VISION) {
                        BufferedImage rendered = renderer.renderImageWithDPI(page - 1, SCANNED_PDF_DPI, ImageType.RGB);
                        byte[] jpeg = encodeCompactJpeg(rendered);
                        if (jpeg.length > 0) {
                            scannedJpegs.add(jpeg);
                        }
                    }
                }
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

    private static int countNonWhitespace(String text) {
        if (text == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isWhitespace(text.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    private static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replace("\u0000", "")
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
