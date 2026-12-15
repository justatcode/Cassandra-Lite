package com.example.hostmonitor;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public final class AiAlertAdvisor implements AlertAdvisor {
    private static final Logger LOGGER = Logger.getLogger(AiAlertAdvisor.class.getName());

    private final boolean enabled;
    private final AlertAdviceClient client;
    private final Executor executor;
    private final AtomicReference<AlertAdvice> latest = new AtomicReference<>();
    private final AtomicLong droppedRequests = new AtomicLong();

    public AiAlertAdvisor(
            @Value("${monitor.ai-advisor.enabled:false}") boolean enabled,
            @Value("${monitor.ai-advisor.api-key:}") String apiKey,
            AlertAdviceClient client,
            @Qualifier("alertAdviceExecutor") Executor executor) {
        if (enabled && apiKey.isBlank()) {
            throw new IllegalStateException(
                    "AI advisor is enabled but AI_ADVISOR_API_KEY is not configured");
        }
        this.enabled = enabled;
        this.client = client;
        this.executor = executor;
    }

    @Override
    public void submit(AlertEvent event) {
        if (!enabled || event.eventType() != AlertEventType.TRIGGERED) {
            return;
        }

        AlertAdvice pending = result(event, "pending", null, null);
        latest.set(pending);
        try {
            executor.execute(() -> generateAdvice(event, pending));
        } catch (RejectedExecutionException exception) {
            droppedRequests.incrementAndGet();
            latest.compareAndSet(
                    pending,
                    result(event, "error", null, "AI advice queue is full; request was dropped"));
            LOGGER.warning("AI advice queue is full; an alert request was dropped");
        }
    }

    public AlertAdviceStatus status() {
        AlertAdvice current = latest.get();
        String status = !enabled
                ? "disabled"
                : current == null ? "idle" : current.status();
        return new AlertAdviceStatus(enabled, status, droppedRequests.get(), current);
    }

    private void generateAdvice(AlertEvent event, AlertAdvice pending) {
        try {
            String advice = client.advise(event);
            if (advice == null || advice.isBlank()) {
                throw new IllegalStateException("AI advisor returned empty advice");
            }
            updateIfCurrent(pending, result(event, "ready", advice, null));
        } catch (RuntimeException exception) {
            updateIfCurrent(
                    pending,
                    result(event, "error", null, "AI advice request failed; check service logs"));
            LOGGER.log(
                    Level.WARNING,
                    "AI advice request failed for event {0} ({1})",
                    new Object[] {event.eventId(), exception.getClass().getSimpleName()});
        }
    }

    private void updateIfCurrent(AlertAdvice expected, AlertAdvice replacement) {
        latest.updateAndGet(current -> current != null
                && current.eventId().equals(expected.eventId())
                        ? replacement
                        : current);
    }

    private static AlertAdvice result(
            AlertEvent event, String status, String advice, String error) {
        return new AlertAdvice(
                event.eventId(),
                event.eventTimestamp(),
                event.metric(),
                event.value(),
                event.threshold(),
                status,
                advice,
                error);
    }
}
