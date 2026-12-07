package com.parrotalk.backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "application.ielts-writing")
@Data
public class IeltsWritingProperties {

    private boolean seedEnabled = true;
    private AnthropicProperties anthropic = new AnthropicProperties();
    private NlpProperties nlp = new NlpProperties();
    private QuotaProperties quota = new QuotaProperties();

    @Data
    public static class AnthropicProperties {
        private String baseUrl = "https://api.anthropic.com";
        private String apiKeys = "";
        private String model = "claude-haiku-4-5";
        private String visionModel = "claude-haiku-4-5";
        private String apiVersion = "2023-06-01";
        private int maxTokens = 4096;
        private int timeoutSeconds = 60;
        private boolean promptCachingEnabled = true;
        private boolean fallbackToAiCore = false;
    }

    @Data
    public static class NlpProperties {
        private int poolSize = 1;
        private int executorThreads = 1;
        private int executorQueueCapacity = 32;
        private int timeoutSeconds = 15;
    }

    @Data
    public static class QuotaProperties {
        private String timezone = "Asia/Bangkok";
        private int userDailyLimit = 5;
        private int proUserDailyLimit = 20;
        private int adminDailyLimit = -1;
    }
}
