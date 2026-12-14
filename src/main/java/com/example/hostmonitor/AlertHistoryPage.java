package com.example.hostmonitor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AlertHistoryPage(
        LocalDate date,
        int limit,
        boolean hasMore,
        UUID nextCursor,
        List<AlertEvent> events) {}
