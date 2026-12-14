package com.example.hostmonitor;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class AlertHistoryService {
    private static final int MAX_PAGE_SIZE = 100;

    private final AlertEventStore store;

    public AlertHistoryService(AlertEventStore store) {
        this.store = store;
    }

    public AlertHistoryPage read(String requestedDate, int limit, String requestedCursor) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new InvalidHistoryQueryException("limit must be between 1 and 100");
        }

        LocalDate date = parseDate(requestedDate);
        UUID cursor = parseCursor(requestedCursor);
        List<AlertEvent> rows;
        try {
            rows = store.read(date, cursor, limit + 1);
        } catch (RuntimeException exception) {
            throw new AlertHistoryUnavailableException(
                    "Cassandra alert history is unavailable", exception);
        }

        boolean hasMore = rows.size() > limit;
        List<AlertEvent> events = List.copyOf(rows.subList(0, Math.min(rows.size(), limit)));
        UUID nextCursor = hasMore ? events.get(events.size() - 1).eventId() : null;
        return new AlertHistoryPage(date, limit, hasMore, nextCursor, events);
    }

    private static LocalDate parseDate(String requestedDate) {
        if (requestedDate == null || requestedDate.isBlank()) {
            return LocalDate.now(ZoneOffset.UTC);
        }
        try {
            return LocalDate.parse(requestedDate);
        } catch (DateTimeParseException exception) {
            throw new InvalidHistoryQueryException("date must use YYYY-MM-DD format");
        }
    }

    private static UUID parseCursor(String requestedCursor) {
        if (requestedCursor == null || requestedCursor.isBlank()) {
            return null;
        }
        UUID cursor;
        try {
            cursor = UUID.fromString(requestedCursor);
        } catch (IllegalArgumentException exception) {
            throw new InvalidHistoryQueryException("cursor must be a time-based UUID");
        }
        if (cursor.version() != 1) {
            throw new InvalidHistoryQueryException("cursor must be a time-based UUID");
        }
        return cursor;
    }
}
