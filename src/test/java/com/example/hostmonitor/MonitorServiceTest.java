package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class MonitorServiceTest {
    @Test
    void recordsOnlyAlertTransitionsAndAlertReadsDoNotWriteHistory() {
        MutableMetricsCollector collector = new MutableMetricsCollector(metrics(
                "2026-01-01T00:00:00Z", 86, 91, 90, 70));
        List<AlertEvent> recorded = new ArrayList<>();
        List<AlertEvent> advised = new ArrayList<>();
        MonitorService service =
                new MonitorService(collector, recorded::addAll, advised::add, "test-node");

        service.sampleNow();
        assertThat(recorded)
                .extracting(AlertEvent::eventType)
                .containsOnly(AlertEventType.TRIGGERED);
        assertThat(recorded).extracting(AlertEvent::nodeId).containsOnly("test-node");
        assertThat(advised)
                .extracting(AlertEvent::eventType)
                .containsOnly(AlertEventType.TRIGGERED);
        assertThat(service.activeAlerts()).hasSize(3);
        assertThat(recorded).hasSize(3);
        assertThat(advised).hasSize(3);

        collector.set(metrics("2026-01-01T00:00:05Z", 87, 92, 91, 70));
        service.sampleNow();
        assertThat(recorded).hasSize(3);
        assertThat(advised).hasSize(3);

        collector.set(metrics("2026-01-01T00:00:10Z", 20, 30, 40, 10));
        service.sampleNow();
        assertThat(recorded)
                .extracting(AlertEvent::eventType)
                .containsExactly(
                        AlertEventType.TRIGGERED,
                        AlertEventType.TRIGGERED,
                        AlertEventType.TRIGGERED,
                        AlertEventType.RESOLVED,
                        AlertEventType.RESOLVED,
                        AlertEventType.RESOLVED);
        assertThat(advised).hasSize(3);
        assertThat(recorded.get(3).message()).contains("resolved");
    }

    @Test
    void recordsAResolutionUsingTheCurrentThresholdAfterConfigChanges() throws Exception {
        MutableMetricsCollector collector = new MutableMetricsCollector(metrics(
                "2026-01-01T00:00:00Z", 86, 20, 20, 10));
        List<AlertEvent> recorded = new ArrayList<>();
        List<AlertEvent> advised = new ArrayList<>();
        MonitorService service =
                new MonitorService(collector, recorded::addAll, advised::add, "test-node");
        service.sampleNow();
        service.updateThresholds(
                new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"cpu_percent\":95}"));
        collector.set(metrics("2026-01-01T00:00:05Z", 92, 20, 20, 10));
        service.sampleNow();
        assertThat(recorded).hasSize(2);
        assertThat(recorded.get(1).eventType()).isEqualTo(AlertEventType.RESOLVED);
        assertThat(recorded.get(1).threshold()).isEqualTo(95);
        assertThat(recorded.get(1).message()).contains("below the current 95.0% threshold");
        assertThat(advised).hasSize(1);
    }

    private static Metrics metrics(
            String timestamp, double cpu, double memory, double disk, double swap) {
        return new Metrics(
                Instant.parse(timestamp), cpu, memory, 1, 2, swap, 1, 2,
                "/", disk, 1, 2, List.of(0.1, 0.1, 0.1), 10, 60);
    }

    private static final class MutableMetricsCollector implements MetricsCollector {
        private Metrics current;

        private MutableMetricsCollector(Metrics current) {
            this.current = current;
        }

        void set(Metrics next) {
            current = next;
        }

        @Override
        public Metrics collect() {
            return current;
        }
    }
}
