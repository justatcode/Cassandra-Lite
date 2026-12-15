package com.example.hostmonitor;

import java.time.Instant;
import java.util.UUID;

public record AlertAdvice(
        UUID eventId,
        Instant triggeredAt,
        String metric,
        double value,
        double threshold,
        String status,
        String advice,
        String error) {}
