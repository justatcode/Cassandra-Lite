package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class BufferedAlertEventSinkTest {
    @Test
    void retriesAFailedBatchAndReportsRecovery() throws InterruptedException {
        AtomicInteger attempts = new AtomicInteger();
        List<AlertEvent> written = new ArrayList<>();
        int[] observedRetention = new int[1];
        AlertEventStore store = new AlertEventStore() {
            @Override
            public void write(List<AlertEvent> events, int retentionSeconds) {
                if (attempts.getAndIncrement() == 0) {
                    throw new IllegalStateException("test outage");
                }
                written.addAll(events);
                observedRetention[0] = retentionSeconds;
            }

            @Override
            public List<AlertEvent> read(
                    java.time.LocalDate date, java.util.UUID before, int limit) {
                return List.of();
            }
        };
        BufferedAlertEventSink sink = new BufferedAlertEventSink(store, 4, 2, 90);
        AlertEvent event = triggeredEvent();
        sink.record(List.of(event));

        sink.flushPending();
        assertThat(sink.health().status()).isEqualTo("degraded");
        assertThat(sink.health().pendingEvents()).isEqualTo(1);
        assertThat(sink.health().lastError()).isEqualTo("IllegalStateException");

        Thread.sleep(1_100);
        sink.flushPending();

        assertThat(written).containsExactly(event);
        assertThat(observedRetention[0]).isEqualTo(90 * 86_400);
        assertThat(sink.health().status()).isEqualTo("healthy");
        assertThat(sink.health().pendingEvents()).isZero();
        assertThat(sink.health().lastSuccessfulWrite()).isNotNull();
        assertThat(sink.health().lastFailure()).isNotNull();
        assertThat(sink.health().lastError()).isNull();
    }

    @Test
    void countsEventsDroppedWhenTheBoundedQueueIsFull() {
        AlertEventStore store = new AlertEventStore() {
            @Override
            public void write(List<AlertEvent> events, int retentionSeconds) {}

            @Override
            public List<AlertEvent> read(
                    java.time.LocalDate date, java.util.UUID before, int limit) {
                return List.of();
            }
        };
        BufferedAlertEventSink sink = new BufferedAlertEventSink(store, 1, 1, 1);

        sink.record(List.of(triggeredEvent(), triggeredEvent()));

        assertThat(sink.health().status()).isEqualTo("degraded");
        assertThat(sink.health().pendingEvents()).isEqualTo(1);
        assertThat(sink.health().droppedEvents()).isEqualTo(1);
    }

    private static AlertEvent triggeredEvent() {
        return AlertEvent.triggered(
                Instant.parse("2026-01-01T00:00:00Z"),
                new Alert("cpu_percent", 90, 85, "warning", "CPU is high"));
    }
}
