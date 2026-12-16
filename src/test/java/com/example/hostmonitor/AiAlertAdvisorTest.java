package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class AiAlertAdvisorTest {
    @Test
    void disabledAdvisorDoesNotCallTheProvider() {
        AtomicInteger calls = new AtomicInteger();
        AiAlertAdvisor advisor = new AiAlertAdvisor(
                settings(false, "custom", "", "", "test-key"),
                event -> {
                    calls.incrementAndGet();
                    return "advice";
                }, Runnable::run);

        advisor.submit(triggeredEvent());

        assertThat(calls).hasValue(0);
        assertThat(advisor.status().enabled()).isFalse();
        assertThat(advisor.status().status()).isEqualTo("disabled");
        assertThat(advisor.status().latest()).isNull();
    }

    @Test
    void submitsOnlyTriggeredEventsAndPublishesAdvice() {
        AtomicInteger calls = new AtomicInteger();
        AiAlertAdvisor advisor = new AiAlertAdvisor(
                settings(true, "custom", "", "", "test-key"),
                event -> {
                    calls.incrementAndGet();
                    return "Check the workload using CPU.";
                }, Runnable::run);
        AlertEvent triggered = triggeredEvent();

        advisor.submit(AlertEvent.resolved(
                Instant.parse("2026-01-01T00:00:05Z"),
                new Alert("cpu_percent", 86, 85, "warning", "CPU alert"),
                70,
                85));
        assertThat(advisor.status().status()).isEqualTo("idle");

        advisor.submit(triggered);

        assertThat(calls).hasValue(1);
        assertThat(advisor.status().status()).isEqualTo("ready");
        assertThat(advisor.status().latest().eventId()).isEqualTo(triggered.eventId());
        assertThat(advisor.status().latest().advice())
                .isEqualTo("Check the workload using CPU.");
        assertThat(advisor.status().latest().error()).isNull();
    }

    @Test
    void exposesProviderFailuresWithoutReturningExceptionDetails() {
        AiAlertAdvisor advisor = new AiAlertAdvisor(
                settings(true, "custom", "", "", "test-key"),
                event -> {
                    throw new IllegalStateException("sensitive provider response");
                },
                Runnable::run);

        advisor.submit(triggeredEvent());

        assertThat(advisor.status().status()).isEqualTo("error");
        assertThat(advisor.status().latest().error()).isEqualTo(
                "AI advice request failed; check service logs");
        assertThat(advisor.status().latest().error()).doesNotContain("sensitive");
    }

    @Test
    void queuesAdviceInsteadOfCallingTheProviderInline() {
        AtomicReference<Runnable> queuedTask = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        AiAlertAdvisor advisor = new AiAlertAdvisor(
                settings(true, "custom", "", "", "test-key"),
                event -> {
                    calls.incrementAndGet();
                    return "Check CPU consumers.";
                },
                queuedTask::set);

        advisor.submit(triggeredEvent());

        assertThat(calls).hasValue(0);
        assertThat(advisor.status().status()).isEqualTo("pending");
        queuedTask.get().run();
        assertThat(calls).hasValue(1);
        assertThat(advisor.status().status()).isEqualTo("ready");
    }

    @Test
    void countsRequestsRejectedByTheBoundedQueue() {
        AiAlertAdvisor advisor = new AiAlertAdvisor(
                settings(true, "custom", "", "", "test-key"),
                event -> "unused",
                command -> {
                    throw new RejectedExecutionException("queue full");
                });

        advisor.submit(triggeredEvent());

        assertThat(advisor.status().status()).isEqualTo("error");
        assertThat(advisor.status().droppedRequests()).isEqualTo(1);
        assertThat(advisor.status().latest().error())
                .contains("queue is full");
    }

    @Test
    void refusesToEnableWithoutAnApiKey() {
        assertThatThrownBy(() -> settings(true, "gemini", "or-key", "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AI_ADVISOR_API_KEY_G");
    }

    private static AiAdvisorSettings settings(
            boolean enabled,
            String provider,
            String openRouterApiKey,
            String geminiApiKey,
            String customApiKey) {
        return new AiAdvisorSettings(
                enabled,
                provider,
                openRouterApiKey,
                geminiApiKey,
                customApiKey,
                "",
                "test-model");
    }

    private static AlertEvent triggeredEvent() {
        return AlertEvent.triggered(
                Instant.parse("2026-01-01T00:00:00Z"),
                new Alert("cpu_percent", 90, 85, "warning", "CPU alert"));
    }
}
