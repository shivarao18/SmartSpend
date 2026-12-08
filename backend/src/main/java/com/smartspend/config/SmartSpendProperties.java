package com.smartspend.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties(prefix = "smartspend")
public class SmartSpendProperties {

    private final Ai ai = new Ai();
    private final Cache cache = new Cache();
    private boolean seedOnStartup = true;
    private int dataYear = 2025;

    public Ai getAi() {
        return ai;
    }

    public Cache getCache() {
        return cache;
    }

    public boolean isSeedOnStartup() {
        return seedOnStartup;
    }

    public void setSeedOnStartup(boolean seedOnStartup) {
        this.seedOnStartup = seedOnStartup;
    }

    public int getDataYear() {
        return dataYear;
    }

    public void setDataYear(int dataYear) {
        this.dataYear = dataYear;
    }

    public boolean openaiReady() {
        return "openai".equalsIgnoreCase(ai.mode) && StringUtils.hasText(ai.openai.apiKey);
    }

    public static class Ai {
        private String mode = "offline";
        private final OpenAi openai = new OpenAi();

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public OpenAi getOpenai() {
            return openai;
        }
    }

    public static class OpenAi {
        private String baseUrl = "https://api.openai.com";
        private String apiKey = "";
        private String chatModel = "gpt-4o-mini";
        private String embeddingModel = "text-embedding-3-small";
        private Integer embeddingDimensions = 384;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getChatModel() {
            return chatModel;
        }

        public void setChatModel(String chatModel) {
            this.chatModel = chatModel;
        }

        public String getEmbeddingModel() {
            return embeddingModel;
        }

        public void setEmbeddingModel(String embeddingModel) {
            this.embeddingModel = embeddingModel;
        }

        public Integer getEmbeddingDimensions() {
            return embeddingDimensions;
        }

        public void setEmbeddingDimensions(Integer embeddingDimensions) {
            this.embeddingDimensions = embeddingDimensions;
        }
    }

    public static class Cache {
        private Duration summaryTtl = Duration.ofMinutes(5);

        public Duration getSummaryTtl() {
            return summaryTtl;
        }

        public void setSummaryTtl(Duration summaryTtl) {
            this.summaryTtl = summaryTtl;
        }
    }
}
