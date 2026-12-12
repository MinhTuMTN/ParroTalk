package com.parrotalk.backend.constant.reading;

import java.util.Locale;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;

/**
 * Origin source type of an IELTS Reading test.
 *
 * @author MinhTuMTN
 */
public enum ReadingSourceType {
    SYSTEM_SEED,
    PDF_UPLOAD,
    DOCX_UPLOAD,
    TXT_UPLOAD,
    TEXT_PASTE,
    ADMIN_CREATED;

    /**
     * Resolves an upload {@link ReadingSourceType} from file extension or MIME content type.
     *
     * @param filename       uploaded file name
     * @param rawContentType uploaded MIME content type
     * @return matching upload source type, or empty if unsupported
     */
    public static Optional<ReadingSourceType> fromUpload(String filename, String rawContentType) {
        String ext = StringUtils.substringAfterLast(StringUtils.defaultString(filename), ".")
                .toLowerCase(Locale.ROOT);
        String contentType = StringUtils.defaultString(rawContentType).toLowerCase(Locale.ROOT);
        if ("pdf".equals(ext) || contentType.contains("pdf")) {
            return Optional.of(PDF_UPLOAD);
        }
        if ("docx".equals(ext) || contentType.contains("wordprocessingml")) {
            return Optional.of(DOCX_UPLOAD);
        }
        if ("txt".equals(ext) || "md".equals(ext) || contentType.startsWith("text/")) {
            return Optional.of(TXT_UPLOAD);
        }
        return Optional.empty();
    }
}
