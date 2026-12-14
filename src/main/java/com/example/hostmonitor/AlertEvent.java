package com.example.hostmonitor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.datastax.oss.driver.api.core.uuid.Uuids;

public record AlertEvent(
        LocalDate eventDate,
        UUID eventId,
        Instant eventTimestamp,
        AlertEventType eventType,
        String metric,
        double value,
        double threshold,
        String severity,
        String message) {

    static AlertEvent triggered(Instant timestamp, Alert alert) {
        return create(timestamp, AlertEventType.TRIGGERED, alert.metric(), alert.value(),
                alert.threshold(), alert.severity(), alert.message());
    }

    static AlertEvent resolved(
            Instant timestamp, Alert alert, double currentValue, double currentThreshold) {
        String label = switch (alert.metric()) {
            case "cpu_percent" -> "CPU";
            case "memory_percent" -> "Memory";
            case "disk_percent" -> "Disk";
            case "swap_percent" -> "Swap";
            default -> alert.metric();
        };
        String message = "%s alert resolved at %.1f%%, below the current %.1f%% threshold"
                .formatted(label, currentValue, currentThreshold);
        return create(timestamp, AlertEventType.RESOLVED, alert.metric(), currentValue,
                currentThreshold, "info", message);
    }

    private static AlertEvent create(
            Instant timestamp,
            AlertEventType eventType,
            String metric,
            double value,
            double threshold,
            String severity,
            String message) {
        return new AlertEvent(
                timestamp.atZone(ZoneOffset.UTC).toLocalDate(),
                Uuids.timeBased(),
                timestamp,
                eventType,
                metric,
                value,
                threshold,
                severity,
                message);
    }
}
