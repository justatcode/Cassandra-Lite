package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AlertHistoryServiceTest {
    @Test
    void returnsBoundedPagesInDescendingTimeUuidOrder() {
        List<AlertEvent> events = List.of(
                event("2026-01-01T00:00:01Z"),
                event("2026-01-01T00:00:02Z"),
                event("2026-01-01T00:00:03Z"));
        AlertEventStore store = new InMemoryStore(events);
        AlertHistoryService service = new AlertHistoryService(store);

        AlertHistoryPage first = service.read("2026-01-01", 2, null);
        AlertHistoryPage second =
                service.read("2026-01-01", 2, first.nextCursor().toString());

        assertThat(first.date()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(first.events()).containsExactly(events.get(2), events.get(1));
        assertThat(first.hasMore()).isTrue();
        assertThat(first.nextCursor()).isEqualTo(events.get(1).eventId());
        assertThat(second.events()).containsExactly(events.get(0));
        assertThat(second.hasMore()).isFalse();
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void rejectsInvalidDatesLimitsAndCursors() {
        AlertHistoryService service = new AlertHistoryService(new InMemoryStore(List.of()));

        assertThatThrownBy(() -> service.read("yesterday", 50, null))
                .isInstanceOf(InvalidHistoryQueryException.class)
                .hasMessageContaining("YYYY-MM-DD");
        assertThatThrownBy(() -> service.read(null, 101, null))
                .isInstanceOf(InvalidHistoryQueryException.class)
                .hasMessageContaining("between 1 and 100");
        assertThatThrownBy(() -> service.read(null, 50, "not-a-uuid"))
                .isInstanceOf(InvalidHistoryQueryException.class)
                .hasMessageContaining("time-based UUID");
        assertThatThrownBy(() -> service.read(null, 50, UUID.randomUUID().toString()))
                .isInstanceOf(InvalidHistoryQueryException.class)
                .hasMessageContaining("time-based UUID");
    }

    @Test
    void reportsStoreFailuresAsHistoryUnavailable() {
        AlertEventStore store = new InMemoryStore(List.of()) {
            @Override
            public List<AlertEvent> read(LocalDate date, UUID before, int limit) {
                throw new IllegalStateException("Cassandra unavailable");
            }
        };

        assertThatThrownBy(() -> new AlertHistoryService(store).read(null, 50, null))
                .isInstanceOf(AlertHistoryUnavailableException.class)
                .hasMessage("Cassandra alert history is unavailable");
    }

    private static AlertEvent event(String timestamp) {
        return AlertEvent.triggered(
                Instant.parse(timestamp),
                new Alert("cpu_percent", 90, 85, "warning", "CPU is high"));
    }

    private static class InMemoryStore implements AlertEventStore {
        private final List<AlertEvent> events;

        InMemoryStore(List<AlertEvent> events) {
            this.events = new ArrayList<>(events);
        }

        @Override
        public void write(List<AlertEvent> events, int retentionSeconds) {
            this.events.addAll(events);
        }

        @Override
        public List<AlertEvent> read(LocalDate date, UUID before, int limit) {
            return events.stream()
                    .filter(event -> event.eventDate().equals(date))
                    .filter(event -> before == null
                            || event.eventId().timestamp() < before.timestamp())
                    .sorted(Comparator.comparingLong(
                            (AlertEvent event) -> event.eventId().timestamp()).reversed())
                    .limit(limit)
                    .toList();
        }
    }
}
