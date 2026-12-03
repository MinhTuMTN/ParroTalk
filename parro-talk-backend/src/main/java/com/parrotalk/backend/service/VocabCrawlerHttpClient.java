package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Synchronous HTTP client for {@code parro-talk-vocab-crawler} {@code POST /api/v1/crawl}.
 *
 * <p>Serializes and parses payloads explicitly via the Jackson 2 {@link ObjectMapper} so Spring Boot 4's
 * default Jackson 3 {@link RestClient} converter never attempts to instantiate Jackson 2 {@link JsonNode}.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabCrawlerHttpClient {

    /** Default IPv4 base URL when {@code app.vocab-crawler.base-url} is blank */
    private static final String DEFAULT_BASE_URL = "http://127.0.0.1:8002";

    /** Relative endpoint path for crawling a single vocabulary word */
    private static final String CRAWL_ENDPOINT = "/api/v1/crawl";

    /** JSON field name for the word */
    private static final String FIELD_WORD = "word";

    /** JSON field name for the crawl status */
    private static final String FIELD_STATUS = "status";

    /** JSON field name for the dictionary data source */
    private static final String FIELD_DATA_SOURCE = "dataSource";

    /** JSON field name for the error message */
    private static final String FIELD_ERROR = "error";

    /** JSON field name for the dictionary payload */
    private static final String FIELD_PAYLOAD = "payload";

    /** Fallback crawl status when omitted in response */
    private static final String DEFAULT_STATUS_FAILED = "FAILED";

    /** Fallback data source when omitted in response */
    private static final String DEFAULT_DATA_SOURCE_NOT_FOUND = "NOT_FOUND";

    /** Minimum allowed timeout in seconds */
    private static final int MIN_TIMEOUT_SECONDS = 1;

    /** Maximum connect timeout in seconds */
    private static final int MAX_CONNECT_TIMEOUT_SECONDS = 5;

    /** Jackson 2 object mapper used for request serialization and response tree parsing */
    private final ObjectMapper objectMapper;

    /** Base URL of the vocabulary crawler service. */
    @Value("${app.vocab-crawler.base-url:http://127.0.0.1:8002}")
    private String baseUrl;

    /** HTTP read timeout in seconds for crawler requests. */
    @Value("${app.vocab-crawler.timeout-seconds:15}")
    private int timeoutSeconds;

    /** Configured REST client used to invoke the crawler service. */
    private RestClient restClient;

    /**
     * Initializes the normalized base URL and underlying {@link RestClient} after property injection.
     */
    @PostConstruct
    void init() {
        this.baseUrl = normalizeBaseUrl(this.baseUrl);
        this.restClient = buildRestClient(this.baseUrl, this.timeoutSeconds);
    }

    /**
     * Sends a synchronous crawl request for a normalized vocabulary word.
     *
     * @param normalizedWord normalized word to crawl
     * @return parsed {@link CrawlResponse} from the crawler service
     * @throws IllegalArgumentException if {@code normalizedWord} is blank
     */
    public CrawlResponse crawlWord(String normalizedWord) {
        if (StringUtils.isBlank(normalizedWord)) {
            throw new IllegalArgumentException("normalizedWord must not be blank");
        }
        String cleanWord = normalizedWord.trim();
        try {
            // Serialize and read as raw String so Spring Boot 4's Jackson 3 RestClient skips Jackson 2 JsonNode
            String requestBody = objectMapper.writeValueAsString(Map.of(FIELD_WORD, cleanWord));
            String rawBody = restClient.post()
                    .uri(CRAWL_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            if (StringUtils.isBlank(rawBody)) {
                throw new IllegalStateException("Vocab crawler returned empty response for word: " + cleanWord);
            }

            JsonNode root = objectMapper.readTree(rawBody);
            String word = root.path(FIELD_WORD).asText(cleanWord);
            String status = root.path(FIELD_STATUS).asText(DEFAULT_STATUS_FAILED);
            String dataSource = root.path(FIELD_DATA_SOURCE).asText(DEFAULT_DATA_SOURCE_NOT_FOUND);
            String error = root.path(FIELD_ERROR).isNull() ? null : root.path(FIELD_ERROR).asText(null);
            JsonNode payload = root.path(FIELD_PAYLOAD);

            return new CrawlResponse(word, status, dataSource, error, payload);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to parse vocab crawler JSON for '{}' ({}): {}", cleanWord, baseUrl, ex.getMessage());
            throw new IllegalStateException("Failed to parse vocab crawler response for word: " + cleanWord, ex);
        } catch (RuntimeException ex) {
            log.warn("Vocab crawler HTTP call failed for '{}' ({}): {}", cleanWord, baseUrl, ex.getMessage());
            throw ex;
        }
    }

    /**
     * Builds a configured {@link RestClient} with bounded connect and read timeouts.
     *
     * @param normalizedBaseUrl normalized crawler base URL
     * @param timeoutSeconds    configured read timeout in seconds
     * @return configured {@link RestClient} instance
     */
    private static RestClient buildRestClient(String normalizedBaseUrl, int timeoutSeconds) {
        int clampedSeconds = Math.max(MIN_TIMEOUT_SECONDS, timeoutSeconds);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(Math.min(MAX_CONNECT_TIMEOUT_SECONDS, clampedSeconds)));
        factory.setReadTimeout(Duration.ofSeconds(clampedSeconds));
        return RestClient.builder()
                .baseUrl(normalizedBaseUrl)
                .requestFactory(factory)
                .build();
    }

    /**
     * Normalizes the configured base URL by falling back to {@link #DEFAULT_BASE_URL} when blank
     * and stripping any trailing slashes.
     *
     * @param baseUrl raw base URL property
     * @return normalized base URL without trailing slashes
     */
    private static String normalizeBaseUrl(String baseUrl) {
        if (StringUtils.isBlank(baseUrl)) {
            return DEFAULT_BASE_URL;
        }
        return baseUrl.trim().replaceAll("/+$", "");
    }
}
