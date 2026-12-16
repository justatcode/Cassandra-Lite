package com.example.hostmonitor;

import java.util.Locale;

public enum AiAdvisorProvider {
    OPENROUTER(
            "AI_ADVISOR_API_KEY_OR",
            "https://openrouter.ai/api/v1/chat/completions",
            "meta/muse-ember-1.1:free"),
    GEMINI(
            "AI_ADVISOR_API_KEY_G",
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            ""),
    CUSTOM(
            "AI_ADVISOR_API_KEY",
            "https://api.openai.com/v1/chat/completions",
            "gpt-4.1-mini");

    private final String keyVariable;
    private final String defaultApiUrl;
    private final String defaultModel;

    AiAdvisorProvider(String keyVariable, String defaultApiUrl, String defaultModel) {
        this.keyVariable = keyVariable;
        this.defaultApiUrl = defaultApiUrl;
        this.defaultModel = defaultModel;
    }

    public static AiAdvisorProvider resolve(
            String configuredProvider, String openRouterApiKey, String geminiApiKey) {
        String normalized = configuredProvider == null
                ? "auto"
                : configuredProvider.strip().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.equals("auto")) {
            if (hasText(openRouterApiKey)) {
                return OPENROUTER;
            }
            if (hasText(geminiApiKey)) {
                return GEMINI;
            }
            return CUSTOM;
        }
        return switch (normalized) {
            case "openrouter", "or" -> OPENROUTER;
            case "gemini", "google" -> GEMINI;
            case "custom" -> CUSTOM;
            default -> throw new IllegalArgumentException(
                    "AI_ADVISOR_PROVIDER must be auto, openrouter, gemini, or custom");
        };
    }

    public String selectApiKey(
            String openRouterApiKey, String geminiApiKey, String customApiKey) {
        return switch (this) {
            case OPENROUTER -> defaultString(openRouterApiKey);
            case GEMINI -> defaultString(geminiApiKey);
            case CUSTOM -> defaultString(customApiKey);
        };
    }

    public String keyVariable() {
        return keyVariable;
    }

    public String defaultApiUrl() {
        return defaultApiUrl;
    }

    public String defaultModel() {
        return defaultModel;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String defaultString(String value) {
        return value == null ? "" : value;
    }
}
