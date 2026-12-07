package com.parrotalk.backend.ielts.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.ai.AiUsageRecorder;
import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCoachingDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.service.AiCoreClient;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Dedicated Anthropic Messages API client for IELTS Writing grading, Task 1 Vision chart extraction,
 * and on-demand Band 8+ coaching, with Prompt Caching, forced Tool-Use JSON output, API key rotation,
 * and AI usage tracking.
 */
@Service
@Slf4j
public class AnthropicIeltsClient {

    private static final String PROVIDER_ANTHROPIC = "anthropic";
    private static final List<String> FALLBACK_PROVIDERS = List.of("gemini", "groq");

    private final IeltsWritingProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    @Nullable
    private final AiUsageRecorder usageRecorder;
    @Nullable
    private final AiCoreClient aiCoreClient;

    private final AtomicInteger keyIndex = new AtomicInteger(0);
    private final Map<String, Instant> quarantinedKeys = new ConcurrentHashMap<>();

    @Autowired
    public AnthropicIeltsClient(
            IeltsWritingProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) @Nullable AiUsageRecorder usageRecorder,
            @Autowired(required = false) @Nullable AiCoreClient aiCoreClient) {
        this(properties, objectMapper, buildDefaultRestClient(properties), usageRecorder, aiCoreClient);
    }

    AnthropicIeltsClient(
            IeltsWritingProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            @Nullable AiUsageRecorder usageRecorder,
            @Nullable AiCoreClient aiCoreClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.usageRecorder = usageRecorder;
        this.aiCoreClient = aiCoreClient;
    }

    private static RestClient buildDefaultRestClient(IeltsWritingProperties props) {
        IeltsWritingProperties.AnthropicProperties cfg = props != null && props.getAnthropic() != null
                ? props.getAnthropic()
                : new IeltsWritingProperties.AnthropicProperties();
        int timeoutMs = Math.max(5, cfg.getTimeoutSeconds()) * 1000;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10_000);
        requestFactory.setReadTimeout(timeoutMs);

        String baseUrl = StringUtils.isNotBlank(cfg.getBaseUrl())
                ? cfg.getBaseUrl().trim().replaceAll("/+$", "")
                : "https://api.anthropic.com";

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public AiCallResult<RawIeltsGradingPayload> gradeEssay(
            IeltsWritingPrompt prompt,
            String essayText,
            IeltsVisualDataSpecDto visualSpec,
            IeltsNlpDossierDto dossier,
            String feedbackLanguage) {

        String staticSystemPrompt = IeltsRubricCatalog.systemPromptFor(prompt.getModule(), prompt.getTaskType());
        String userMessage = buildGradingUserMessage(prompt, essayText, visualSpec, dossier, feedbackLanguage);
        List<String> keys = parseApiKeys();

        if (keys.isEmpty()) {
            if (properties.getAnthropic().isFallbackToAiCore() && aiCoreClient != null) {
                log.warn("No Anthropic API keys configured; falling back to AiCoreClient for IELTS grading.");
                return AiUsageContext.withFeature(AiFeature.IELTS_WRITING_GRADING, () ->
                        aiCoreClient.callAndValidateWithMetadata(
                                FALLBACK_PROVIDERS,
                                staticSystemPrompt + "\nReturn ONLY a single valid JSON object matching keys: taTr, cc, lr, gra, inlineIssues, upgradedSentences, overallSummary.",
                                userMessage,
                                RawIeltsGradingPayload.class,
                                raw -> {
                                    validateRawPayload(raw);
                                    return raw;
                                }));
            }
            throw new ParroTalkException(
                    ErrorCode.IELTS_GRADING_FAILED.getMessage(),
                    ErrorCode.IELTS_GRADING_FAILED.name(),
                    ErrorCode.IELTS_GRADING_FAILED.getHttpStatus());
        }

        String model = properties.getAnthropic().getModel();
        boolean cacheEnabled = properties.getAnthropic().isPromptCachingEnabled();
        List<Map<String, Object>> tools = IeltsRubricCatalog.buildGradingTools(cacheEnabled);

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", Math.max(1024, properties.getAnthropic().getMaxTokens()));
        requestBody.put("temperature", 0.1);
        requestBody.put("system", buildSystemBlocks(staticSystemPrompt, cacheEnabled));
        requestBody.put("tools", tools);
        requestBody.put("tool_choice", Map.of("type", "tool", "name", "submit_ielts_assessment"));
        requestBody.put("messages", List.of(Map.of(
                "role", "user",
                "content", userMessage
        )));

        JsonNode toolInput = invokeAnthropicTool(
                keys,
                model,
                AiFeature.IELTS_WRITING_GRADING,
                requestBody,
                "submit_ielts_assessment",
                cacheEnabled);

        RawIeltsGradingPayload payload = objectMapper.convertValue(toolInput, RawIeltsGradingPayload.class);
        validateRawPayload(payload);
        return new AiCallResult<>(payload, PROVIDER_ANTHROPIC + ":" + model);
    }

    public AiCallResult<IeltsVisualDataSpecDto> extractChartVisualData(
            byte[] imageBytes,
            String mimeType,
            String promptText) {

        List<String> keys = parseApiKeys();
        if (keys.isEmpty()) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_VISION_EXTRACTION_FAILED.getMessage(),
                    ErrorCode.IELTS_VISION_EXTRACTION_FAILED.name(),
                    ErrorCode.IELTS_VISION_EXTRACTION_FAILED.getHttpStatus());
        }

        String visionModel = StringUtils.defaultIfBlank(
                properties.getAnthropic().getVisionModel(),
                properties.getAnthropic().getModel());
        String base64 = Base64.getEncoder().encodeToString(imageBytes);

        String instruction = """
                Extract ALL quantitative figures, labels, units, time periods, main trends, key features, and comparisons from this IELTS Writing Task 1 visual.
                Prompt context: "%s"
                Be 100%% faithful to what is visibly shown in the image; do not invent any number that is unreadable or absent.
                """.formatted(StringUtils.defaultIfBlank(promptText, "(not provided)"));

        Map<String, Object> imageBlock = Map.of(
                "type", "image",
                "source", Map.of(
                        "type", "base64",
                        "media_type", mimeType,
                        "data", base64
                )
        );
        Map<String, Object> textBlock = Map.of("type", "text", "text", instruction);

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", visionModel);
        requestBody.put("max_tokens", 2048);
        requestBody.put("temperature", 0.0);
        requestBody.put("tools", IeltsRubricCatalog.buildVisionTools());
        requestBody.put("tool_choice", Map.of("type", "tool", "name", "submit_visual_data_spec"));
        requestBody.put("messages", List.of(Map.of(
                "role", "user",
                "content", List.of(imageBlock, textBlock)
        )));

        JsonNode toolInput = invokeAnthropicTool(
                keys,
                visionModel,
                AiFeature.IELTS_WRITING_VISION,
                requestBody,
                "submit_visual_data_spec",
                false);

        IeltsVisualDataSpecDto spec = objectMapper.convertValue(toolInput, IeltsVisualDataSpecDto.class);
        return new AiCallResult<>(spec, PROVIDER_ANTHROPIC + ":" + visionModel);
    }

    public AiCallResult<IeltsPromptCoachingDto> generatePromptCoaching(
            IeltsWritingPrompt prompt,
            IeltsVisualDataSpecDto visualSpec,
            String feedbackLanguage) {

        String lang = normalizeFeedbackLanguage(feedbackLanguage);
        String systemPrompt = """
                You are an expert IELTS Writing Band 8.5+ instructor.
                Generate a concise, high-scoring essay outline, calibrated C1-C2 vocabulary/collocations, useful grammar structures, and a complete authentic Band 8.0-8.5 model answer for the given IELTS Writing prompt.
                Write `meaning`, `purpose`, `keyPoints`, and `modelEssayHighlights` in %s, while keeping `term`, `example`, `usefulStructures`, and `band8ModelEssay` in natural English.
                """.formatted("en".equals(lang) ? "English" : "Vietnamese (with English IELTS terms)");

        String userMessage = buildCoachingUserMessage(prompt, visualSpec, lang);
        List<String> keys = parseApiKeys();

        if (keys.isEmpty()) {
            if (properties.getAnthropic().isFallbackToAiCore() && aiCoreClient != null) {
                return AiUsageContext.withFeature(AiFeature.IELTS_WRITING_COACHING, () ->
                        aiCoreClient.callAndValidateWithMetadata(
                                FALLBACK_PROVIDERS,
                                systemPrompt + "\nReturn ONLY valid JSON matching keys: feedbackLanguage, outlineSteps, keyVocabulary, usefulStructures, band8ModelEssay, modelEssayHighlights.",
                                userMessage,
                                IeltsPromptCoachingDto.class,
                                dto -> {
                                    if (dto == null || StringUtils.isBlank(dto.getBand8ModelEssay())) {
                                        throw new IllegalArgumentException("Empty coaching model essay");
                                    }
                                    dto.setFeedbackLanguage(lang);
                                    return dto;
                                }));
            }
            throw new ParroTalkException(
                    ErrorCode.IELTS_GRADING_FAILED.getMessage(),
                    ErrorCode.IELTS_GRADING_FAILED.name(),
                    ErrorCode.IELTS_GRADING_FAILED.getHttpStatus());
        }

        String model = properties.getAnthropic().getModel();
        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", 2800);
        requestBody.put("temperature", 0.3);
        requestBody.put("system", systemPrompt);
        requestBody.put("tools", IeltsRubricCatalog.buildCoachingTools());
        requestBody.put("tool_choice", Map.of("type", "tool", "name", "submit_prompt_coaching"));
        requestBody.put("messages", List.of(Map.of(
                "role", "user",
                "content", userMessage
        )));

        JsonNode toolInput = invokeAnthropicTool(
                keys,
                model,
                AiFeature.IELTS_WRITING_COACHING,
                requestBody,
                "submit_prompt_coaching",
                false);

        IeltsPromptCoachingDto coaching = objectMapper.convertValue(toolInput, IeltsPromptCoachingDto.class);
        coaching.setFeedbackLanguage(lang);
        return new AiCallResult<>(coaching, PROVIDER_ANTHROPIC + ":" + model);
    }

    private JsonNode invokeAnthropicTool(
            List<String> keys,
            String model,
            String feature,
            Map<String, Object> requestBody,
            String expectedToolName,
            boolean cacheEnabled) {

        RuntimeException lastError = null;
        int attempts = Math.max(1, keys.size());
        for (int attempt = 0; attempt < attempts; attempt++) {
            String apiKey = selectHealthyKey(keys);
            long startNs = System.nanoTime();
            try {
                String bodyJson = objectMapper.writeValueAsString(requestBody);
                RestClient.RequestBodySpec req = restClient.post()
                        .uri("/v1/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-api-key", apiKey)
                        .header("anthropic-version", StringUtils.defaultIfBlank(properties.getAnthropic().getApiVersion(), "2023-06-01"));

                String rawResponse = req.body(bodyJson).retrieve().body(String.class);
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
                JsonNode root = objectMapper.readTree(rawResponse);

                recordAnthropicUsage(model, feature, root.path("usage"), elapsedMs, cacheEnabled);

                JsonNode contentArr = root.path("content");
                if (contentArr.isArray()) {
                    for (JsonNode block : contentArr) {
                        if ("tool_use".equals(block.path("type").asText())
                                && expectedToolName.equals(block.path("name").asText())) {
                            JsonNode input = block.get("input");
                            if (input != null && input.isObject()) {
                                return input;
                            }
                        }
                    }
                }
                throw new IllegalStateException("Anthropic response missing expected tool_use block: " + expectedToolName);
            } catch (HttpStatusCodeException httpEx) {
                lastError = httpEx;
                int status = httpEx.getStatusCode().value();
                String masked = maskKey(apiKey);
                if (status == 400) {
                    log.error("Anthropic HTTP 400 Bad Request on key {}: {}", masked, httpEx.getResponseBodyAsString());
                    break;
                } else if (status == 401 || status == 403) {
                    quarantinedKeys.put(apiKey, Instant.now().plusSeconds(6 * 3600));
                    log.warn("Quarantined Anthropic key {} for 6h (HTTP {})", masked, status);
                } else if (status == 429 || status == 503 || status == 529) {
                    quarantinedKeys.put(apiKey, Instant.now().plusSeconds(60));
                    log.warn("Anthropic rate-limited/overloaded on key {} (HTTP {}); rotating", masked, status);
                } else {
                    log.error("Anthropic HTTP {} on key {}: {}", status, masked, httpEx.getResponseBodyAsString());
                }
            } catch (Exception e) {
                lastError = e instanceof RuntimeException re ? re : new RuntimeException(e);
                log.warn("Anthropic call failed (model={}, attempt={}/{}): {}", model, attempt + 1, attempts, e.getMessage());
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("All Anthropic API keys failed");
    }

    private void recordAnthropicUsage(String model, String feature, JsonNode usage, long elapsedMs, boolean cacheEnabled) {
        int inputTokens = usage.path("input_tokens").asInt(0);
        int cacheCreate = usage.path("cache_creation_input_tokens").asInt(0);
        int cacheRead = usage.path("cache_read_input_tokens").asInt(0);
        int outputTokens = usage.path("output_tokens").asInt(0);
        int totalInput = inputTokens + cacheCreate + cacheRead;

        log.info("Anthropic [{}] model={} done in {}ms (in={}, cacheCreate={}, cacheRead={}, out={}, caching={})",
                feature, model, elapsedMs, inputTokens, cacheCreate, cacheRead, outputTokens, cacheEnabled);

        if (usageRecorder != null && (totalInput > 0 || outputTokens > 0)) {
            usageRecorder.record(currentUserId(), PROVIDER_ANTHROPIC, model, feature, totalInput, outputTokens, "OK");
        }
    }

    private UUID currentUserId() {
        AiUsageContext.Value ctx = AiUsageContext.current();
        if (ctx != null && ctx.userId() != null) {
            return ctx.userId();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User u) {
            return u.getId();
        }
        return null;
    }

    private List<Map<String, Object>> buildSystemBlocks(String text, boolean cacheEnabled) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("type", "text");
        block.put("text", text);
        if (cacheEnabled) {
            block.put("cache_control", Map.of("type", "ephemeral"));
        }
        return List.of(block);
    }

    private String buildGradingUserMessage(
            IeltsWritingPrompt prompt,
            String essayText,
            IeltsVisualDataSpecDto visualSpec,
            IeltsNlpDossierDto dossier,
            String feedbackLanguage) {

        String lang = normalizeFeedbackLanguage(feedbackLanguage);
        StringBuilder sb = new StringBuilder();
        sb.append("Feedback Language: ").append("en".equals(lang) ? "en (English)" : "vi (Vietnamese)").append("\n");
        sb.append("Module: ").append(prompt.getModule()).append(" | Task: ").append(prompt.getTaskType())
                .append(" | Question Type: ").append(prompt.getQuestionType()).append("\n");
        sb.append("Minimum Words: ").append(prompt.getMinWords()).append("\n");
        sb.append("Prompt Title: ").append(prompt.getTitle()).append("\n");
        sb.append("Prompt Text:\n").append(prompt.getPromptText()).append("\n");

        if (prompt.getTaskType() == IeltsTaskType.TASK_1 && prompt.getModule() == IeltsModule.GENERAL_TRAINING) {
            sb.append("Expected Tone: ").append(StringUtils.defaultIfBlank(prompt.getExpectedTone(), "Match prompt context")).append("\n");
            if (StringUtils.isNotBlank(prompt.getBulletPointsJson())) {
                sb.append("Required Bullet Points: ").append(prompt.getBulletPointsJson()).append("\n");
            }
        }

        if (visualSpec != null) {
            sb.append("\nVISUAL DATA GROUND TRUTH (DO NOT CONTRADICT):\n");
            try {
                sb.append(objectMapper.writeValueAsString(visualSpec)).append("\n");
            } catch (Exception ignored) {
            }
        }

        if (dossier != null) {
            sb.append("\n").append(dossier.toCompactPromptSummary()).append("\n");
        }

        sb.append("\nCANDIDATE ESSAY (verbatim):\n\"\"\"\n").append(essayText).append("\n\"\"\"\n\n");
        sb.append("Call `submit_ielts_assessment` now. Provide evidenceQuotes BEFORE checklist and rawBand for taTr, cc, lr, gra.");
        return sb.toString();
    }

    private String buildCoachingUserMessage(
            IeltsWritingPrompt prompt,
            IeltsVisualDataSpecDto visualSpec,
            String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append("Feedback Language: ").append(lang).append("\n");
        sb.append("Module: ").append(prompt.getModule()).append(" | Task: ").append(prompt.getTaskType())
                .append(" | Type: ").append(prompt.getQuestionType()).append("\n");
        sb.append("Prompt:\n").append(prompt.getPromptText()).append("\n");
        if (StringUtils.isNotBlank(prompt.getBulletPointsJson())) {
            sb.append("Bullets: ").append(prompt.getBulletPointsJson()).append("\n");
        }
        if (StringUtils.isNotBlank(prompt.getExpectedTone())) {
            sb.append("Expected Tone: ").append(prompt.getExpectedTone()).append("\n");
        }
        if (visualSpec != null) {
            try {
                sb.append("Visual Data Spec:\n").append(objectMapper.writeValueAsString(visualSpec)).append("\n");
            } catch (Exception ignored) {
            }
        }
        sb.append("Call `submit_prompt_coaching` now.");
        return sb.toString();
    }

    private void validateRawPayload(RawIeltsGradingPayload raw) {
        if (raw == null || raw.getTaTr() == null || raw.getCc() == null || raw.getLr() == null || raw.getGra() == null) {
            throw new IllegalArgumentException("Incomplete IELTS assessment criteria payload");
        }
        if (raw.getTaTr().getRawBand() == null || raw.getCc().getRawBand() == null
                || raw.getLr().getRawBand() == null || raw.getGra().getRawBand() == null) {
            throw new IllegalArgumentException("Missing integer rawBand in IELTS assessment");
        }
    }

    private List<String> parseApiKeys() {
        String raw = properties.getAnthropic().getApiKeys();
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        List<String> keys = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                keys.add(trimmed);
            }
        }
        return keys;
    }

    private String selectHealthyKey(List<String> keys) {
        Instant now = Instant.now();
        int start = Math.floorMod(keyIndex.getAndIncrement(), keys.size());
        for (int i = 0; i < keys.size(); i++) {
            String candidate = keys.get((start + i) % keys.size());
            Instant until = quarantinedKeys.get(candidate);
            if (until == null || !now.isBefore(until)) {
                quarantinedKeys.remove(candidate);
                return candidate;
            }
        }
        return keys.get(start);
    }

    private String maskKey(String key) {
        if (key == null || key.length() <= 8) return "****";
        return key.substring(0, 6) + "..." + key.substring(key.length() - 4);
    }

    public static String normalizeFeedbackLanguage(String raw) {
        if (raw != null && raw.trim().toLowerCase(Locale.ROOT).startsWith("en")) {
            return "en";
        }
        return "vi";
    }
}
