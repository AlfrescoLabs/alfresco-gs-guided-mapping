package dev.guidedmapping.ai;

import java.time.Duration;

/** AI configuration (the {@code AI_*} keys). An empty base URL means no AI. */
public record AiSettings(
        String baseUrl,
        String model,
        String apiKey,
        int contextTokens,
        int inputTokens,
        int outputTokens,
        Duration timeout,
        boolean redactNames,
        String providerLabel) {

    public boolean configured() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    /**
     * The OpenAI-compatible API root, ending in {@code /v1}. Compose gives for example
     * {@code http://model-runner.docker.internal/engines/v1/}; a URL without {@code /v1} gets it added.
     */
    public String apiRoot() {
        String url = baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url.endsWith("/v1") ? url : url + "/v1";
    }

    /** The key sent to the server; local servers need none, so a placeholder is used. */
    public String effectiveApiKey() {
        return apiKey == null || apiKey.isBlank() ? "not-needed" : apiKey;
    }
}
