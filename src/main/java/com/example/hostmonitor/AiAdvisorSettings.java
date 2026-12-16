package com.example.hostmonitor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class AiAdvisorSettings {
    private final boolean enabled;
    private final AiAdvisorProvider provider;
    private final String apiKey;
    private final String apiUrl;
    private final String model;

    public AiAdvisorSettings(
            @Value("${monitor.ai-advisor.enabled:false}") boolean enabled,
            @Value("${monitor.ai-advisor.provider:auto}") String providerValue,
            @Value("${monitor.ai-advisor.api-key-or:}") String openRouterApiKey,
            @Value("${monitor.ai-advisor.api-key-g:}") String geminiApiKey,
            @Value("${monitor.ai-advisor.api-key:}") String customApiKey,
            @Value("${monitor.ai-advisor.api-url:}") String configuredApiUrl,
            @Value("${monitor.ai-advisor.model:}") String configuredModel) {
        this.enabled = enabled;
        this.provider = AiAdvisorProvider.resolve(
                providerValue, openRouterApiKey, geminiApiKey);
        this.apiKey = provider.selectApiKey(
                openRouterApiKey, geminiApiKey, customApiKey);
        this.apiUrl = configuredApiUrl == null || configuredApiUrl.isBlank()
                ? provider.defaultApiUrl()
                : configuredApiUrl;
        this.model = configuredModel == null || configuredModel.isBlank()
                ? provider.defaultModel()
                : configuredModel;

        if (enabled && apiKey.isBlank()) {
            throw new IllegalStateException(
                    "AI advisor is enabled but " + provider.keyVariable() + " is not configured");
        }
        if (enabled && model.isBlank()) {
            throw new IllegalStateException(
                    "AI advisor is enabled but AI_ADVISOR_MODEL is not configured for Gemini");
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public AiAdvisorProvider provider() {
        return provider;
    }

    public String apiKey() {
        return apiKey;
    }

    public String apiUrl() {
        return apiUrl;
    }

    public String model() {
        return model;
    }

}
