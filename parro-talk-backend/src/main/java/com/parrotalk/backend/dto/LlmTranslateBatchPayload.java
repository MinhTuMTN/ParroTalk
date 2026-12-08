package com.parrotalk.backend.dto;

import java.util.List;

public record LlmTranslateBatchPayload(
        String lessonTitle,
        String targetLanguage,
        List<String> contextBefore,
        List<LlmTranslateRequestItem> segments,
        List<String> contextAfter) {
}
