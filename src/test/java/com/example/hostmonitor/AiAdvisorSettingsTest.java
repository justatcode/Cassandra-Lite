package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AiAdvisorSettingsTest {
    @Test
    void defaultsToMuseEmberWhenOpenRouterHasNoConfiguredModel() {
        AiAdvisorSettings settings = new AiAdvisorSettings(
                true, "openrouter", "openrouter-test-key", "", "", "", "");

        assertThat(settings.model()).isEqualTo("meta/muse-ember-1.1:free");
    }

    @Test
    void autoSelectsOpenRouterWhenBothProviderKeysArePresent() {
        AiAdvisorSettings settings = new AiAdvisorSettings(
                true, "auto", "openrouter-test-key", "gemini-test-key", "", "", "model");

        assertThat(settings.provider()).isEqualTo(AiAdvisorProvider.OPENROUTER);
        assertThat(settings.apiKey()).isEqualTo("openrouter-test-key");
        assertThat(settings.apiUrl()).isEqualTo(
                "https://openrouter.ai/api/v1/chat/completions");
    }

    @Test
    void explicitlySelectingGeminiUsesItsKeyAndDefaultEndpoint() {
        AiAdvisorSettings settings = new AiAdvisorSettings(
                true, "gemini", "openrouter-test-key", "gemini-test-key", "", "", "gemini-model");

        assertThat(settings.provider()).isEqualTo(AiAdvisorProvider.GEMINI);
        assertThat(settings.apiKey()).isEqualTo("gemini-test-key");
        assertThat(settings.apiUrl()).isEqualTo(
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");
    }

    @Test
    void autoSelectsGeminiWhenItIsTheOnlyProviderKey() {
        AiAdvisorSettings settings = new AiAdvisorSettings(
                true, "auto", "", "gemini-test-key", "", "", "gemini-model");

        assertThat(settings.provider()).isEqualTo(AiAdvisorProvider.GEMINI);
        assertThat(settings.apiKey()).isEqualTo("gemini-test-key");
    }

    @Test
    void keepsTheGenericOpenAiCompatibleConfigurationAsTheFallback() {
        AiAdvisorSettings settings = new AiAdvisorSettings(
                true,
                "auto",
                "",
                "",
                "custom-test-key",
                "https://custom.example/v1/chat/completions",
                "custom-model");

        assertThat(settings.provider()).isEqualTo(AiAdvisorProvider.CUSTOM);
        assertThat(settings.apiKey()).isEqualTo("custom-test-key");
        assertThat(settings.apiUrl()).isEqualTo(
                "https://custom.example/v1/chat/completions");
        assertThat(settings.model()).isEqualTo("custom-model");
    }

    @Test
    void requiresAModelWhenGeminiIsSelectedWithoutOneConfigured() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new AiAdvisorSettings(
                        true, "gemini", "", "gemini-test-key", "", "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AI_ADVISOR_MODEL");
    }

    @Test
    void doesNotSendTheGenericKeyToAnExplicitProvider() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new AiAdvisorSettings(
                        true,
                        "gemini",
                        "openrouter-test-key",
                        "",
                        "custom-test-key",
                        "",
                        "gemini-model"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AI_ADVISOR_API_KEY_G");
    }
}
