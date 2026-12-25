package com.ewa.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@ConfigurationProperties(prefix = "ewa")
public class AppProperties {

    private final Security security = new Security();
    private final RateLimit rateLimit = new RateLimit();
    private final Storage storage = new Storage();
    private final Llm llm = new Llm();
    private final Workflow workflow = new Workflow();
    private final Seed seed = new Seed();

    public Security getSecurity() {
        return security;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public Storage getStorage() {
        return storage;
    }

    public Llm getLlm() {
        return llm;
    }

    public Workflow getWorkflow() {
        return workflow;
    }

    public Seed getSeed() {
        return seed;
    }

    public static class Security {
        private String jwtSecret = "ewa-local-dev-jwt-secret-key-please-override-in-production-256bit";
        private long jwtExpirationMs = 86400000L;
        private String corsOrigins = "https://workflow.tmakerchima.cn,http://localhost:5173";

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }

        public long getJwtExpirationMs() {
            return jwtExpirationMs;
        }

        public void setJwtExpirationMs(long jwtExpirationMs) {
            this.jwtExpirationMs = jwtExpirationMs;
        }

        public String getCorsOrigins() {
            return corsOrigins;
        }

        public void setCorsOrigins(String corsOrigins) {
            this.corsOrigins = corsOrigins;
        }

        public List<String> getCorsOriginList() {
            return Arrays.stream(corsOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
    }

    public static class RateLimit {
        private boolean enabled = true;
        private int requestsPerMinute = 240;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getRequestsPerMinute() {
            return requestsPerMinute;
        }

        public void setRequestsPerMinute(int requestsPerMinute) {
            this.requestsPerMinute = requestsPerMinute;
        }
    }

    public static class Storage {
        private String uploadDir = "./storage/uploads";
        private long maxFileSizeBytes = 15L * 1024 * 1024;
        private String allowedExtensions = "pdf,docx,xlsx,csv,png,jpg,jpeg,webp";

        public String getUploadDir() {
            return uploadDir;
        }

        public void setUploadDir(String uploadDir) {
            this.uploadDir = uploadDir;
        }

        public long getMaxFileSizeBytes() {
            return maxFileSizeBytes;
        }

        public void setMaxFileSizeBytes(long maxFileSizeBytes) {
            this.maxFileSizeBytes = maxFileSizeBytes;
        }

        public String getAllowedExtensions() {
            return allowedExtensions;
        }

        public void setAllowedExtensions(String allowedExtensions) {
            this.allowedExtensions = allowedExtensions;
        }

        public Set<String> getAllowedExtensionSet() {
            return Arrays.stream(allowedExtensions.split(","))
                    .map(s -> s.trim().toLowerCase())
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toSet());
        }
    }

    public static class Llm {
        private String mode = "auto";
        private String apiKey = "";
        private String baseUrl = "https://api.openai.com";
        private String model = "gpt-4o-mini";
        private long timeoutMs = 20000L;
        private int maxRetries = 3;

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public boolean hasRealApiKey() {
            return apiKey != null && !apiKey.isBlank() && !"demo-not-configured".equals(apiKey.trim());
        }

        public boolean isOpenAiActive() {
            if ("demo".equalsIgnoreCase(mode)) {
                return false;
            }
            return hasRealApiKey() && ("openai".equalsIgnoreCase(mode) || "auto".equalsIgnoreCase(mode));
        }

        public String resolveActiveMode() {
            return isOpenAiActive() ? "openai" : "demo";
        }

        public String resolveActiveModel() {
            return isOpenAiActive() ? model : "demo-deterministic-v1";
        }
    }

    public static class Workflow {
        private double confidenceThreshold = 0.75;
        private boolean requireApprovalForCustomerUpdate = true;
        private long stepTimeoutMs = 15000L;
        private int stepMaxRetries = 3;
        private long stepRetryBackoffMs = 150L;
        private boolean recoveryEnabled = true;

        public double getConfidenceThreshold() {
            return confidenceThreshold;
        }

        public void setConfidenceThreshold(double confidenceThreshold) {
            this.confidenceThreshold = confidenceThreshold;
        }

        public boolean isRequireApprovalForCustomerUpdate() {
            return requireApprovalForCustomerUpdate;
        }

        public void setRequireApprovalForCustomerUpdate(boolean requireApprovalForCustomerUpdate) {
            this.requireApprovalForCustomerUpdate = requireApprovalForCustomerUpdate;
        }

        public long getStepTimeoutMs() {
            return stepTimeoutMs;
        }

        public void setStepTimeoutMs(long stepTimeoutMs) {
            this.stepTimeoutMs = stepTimeoutMs;
        }

        public int getStepMaxRetries() {
            return stepMaxRetries;
        }

        public void setStepMaxRetries(int stepMaxRetries) {
            this.stepMaxRetries = stepMaxRetries;
        }

        public long getStepRetryBackoffMs() {
            return stepRetryBackoffMs;
        }

        public void setStepRetryBackoffMs(long stepRetryBackoffMs) {
            this.stepRetryBackoffMs = stepRetryBackoffMs;
        }

        public boolean isRecoveryEnabled() {
            return recoveryEnabled;
        }

        public void setRecoveryEnabled(boolean recoveryEnabled) {
            this.recoveryEnabled = recoveryEnabled;
        }
    }

    public static class Seed {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
