package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class OpenAiCompatibleAdviceClientTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void sendsMinimalAlertDataAndReadsChatCompletionText() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = startServer(200, """
                {"choices":[{"message":{"content":"Check the processes using CPU."}}]}
                """, requestBody, authorization);
        try {
            OpenAiCompatibleAdviceClient client = new OpenAiCompatibleAdviceClient(
                    OBJECT_MAPPER,
                    settings("custom", "", "", "test-key", endpoint(server), "test-model"));

            String advice = client.advise(triggeredEvent());

            assertThat(advice).isEqualTo("Check the processes using CPU.");
            assertThat(authorization).hasValue("Bearer test-key");
            assertThat(requestBody.get()).doesNotContain("test-key");
            JsonNode body = OBJECT_MAPPER.readTree(requestBody.get());
            assertThat(body.path("model").asText()).isEqualTo("test-model");
            assertThat(body.path("max_tokens").asInt()).isEqualTo(1_500);
            assertThat(body.has("max_completion_tokens")).isFalse();
            String userContent = body.path("messages").path(1).path("content").asText();
            JsonNode telemetry = OBJECT_MAPPER.readTree(userContent);
            assertThat(telemetry.path("metric").asText()).isEqualTo("cpu_percent");
            assertThat(telemetry.path("value").asDouble()).isEqualTo(90);
            assertThat(telemetry.path("threshold").asDouble()).isEqualTo(85);
            assertThat(telemetry.path("severity").asText()).isEqualTo("warning");
            assertThat(userContent).doesNotContain("process_id", "command_line", "api_key");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsProviderStatusWithoutIncludingItsResponseBody() throws Exception {
        HttpServer server = startServer(
                503,
                """
                {"error":"provider response contains private details"}
                """,
                new AtomicReference<>(),
                new AtomicReference<>());
        try {
            OpenAiCompatibleAdviceClient client = new OpenAiCompatibleAdviceClient(
                    OBJECT_MAPPER,
                    settings("custom", "", "", "test-key", endpoint(server), "test-model"));

            assertThatThrownBy(() -> client.advise(triggeredEvent()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("AI advisor returned HTTP 503")
                    .hasMessageNotContaining("private details");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsTheGeminiKeyWhenGeminiIsSelected() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = startServer(
                200,
                """
                {"choices":[{"message":{"content":"Check memory pressure."}}]}
                """,
                requestBody,
                authorization);
        try {
            OpenAiCompatibleAdviceClient client = new OpenAiCompatibleAdviceClient(
                    OBJECT_MAPPER,
                    settings(
                            "gemini",
                            "openrouter-test-key",
                            "gemini-test-key",
                            "",
                            endpoint(server),
                            "gemini-model"));

            assertThat(client.advise(triggeredEvent())).isEqualTo("Check memory pressure.");
            assertThat(authorization).hasValue("Bearer gemini-test-key");
            JsonNode body = OBJECT_MAPPER.readTree(requestBody.get());
            assertThat(body.path("max_completion_tokens").asInt()).isEqualTo(1_500);
            assertThat(body.has("max_tokens")).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsInsecureNonLoopbackProviderEndpointsWhenMakingARequest() {
        OpenAiCompatibleAdviceClient client = new OpenAiCompatibleAdviceClient(
                OBJECT_MAPPER,
                settings(
                        "custom",
                        "",
                        "",
                        "test-key",
                        "http://provider.example/v1/chat/completions",
                        "test-model"));

        assertThatThrownBy(() -> client.advise(triggeredEvent()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must use HTTPS");
    }

    private static AiAdvisorSettings settings(
            String provider,
            String openRouterApiKey,
            String geminiApiKey,
            String customApiKey,
            String apiUrl,
            String model) {
        return new AiAdvisorSettings(
                true,
                provider,
                openRouterApiKey,
                geminiApiKey,
                customApiKey,
                apiUrl,
                model);
    }

    private static HttpServer startServer(
            int status,
            String response,
            AtomicReference<String> requestBody,
            AtomicReference<String> authorization) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> respond(
                exchange, status, response, requestBody, authorization));
        server.start();
        return server;
    }

    private static void respond(
            HttpExchange exchange,
            int status,
            String response,
            AtomicReference<String> requestBody,
            AtomicReference<String> authorization) throws IOException {
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String endpoint(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
    }

    private static AlertEvent triggeredEvent() {
        return AlertEvent.triggered(
                Instant.parse("2026-01-01T00:00:00Z"),
                new Alert("cpu_percent", 90, 85, "warning", "CPU alert"));
    }
}
