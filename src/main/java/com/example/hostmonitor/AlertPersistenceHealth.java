package com.example.hostmonitor;

import java.time.Instant;

public record AlertPersistenceHealth(
        String status,
        int pendingEvents,
        long droppedEvents,
        Instant lastSuccessfulWrite,
        Instant lastFailure,
        String lastError) {}
