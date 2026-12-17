package com.example.hostmonitor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.datastax.oss.driver.api.core.uuid.Uuids;

public record AlertEvent(
        String nodeId,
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
        return triggered(timestamp, alert, "local");
    }

    static AlertEvent triggered(Instant timestamp, Alert alert, String nodeId) {
        return create(nodeId, timestamp, AlertEventType.TRIGGERED, alert.metric(), alert.value(),
                alert.threshold(), alert.severity(), alert.message());
    }

    static AlertEvent resolved(
            Instant timestamp, Alert alert, double currentValue, double currentThreshold) {
        return resolved(timestamp, alert, currentValue, currentThreshold, "local");
    }

    static AlertEvent resolved(
            Instant timestamp,
            Alert alert,
            double currentValue,
            double currentThreshold,
            String nodeId) {
        String label = switch (alert.metric()) {
            case "cpu_percent" -> "CPU";
            case "memory_percent" -> "Memory";
            case "disk_percent" -> "Disk";
            case "swap_percent" -> "Swap";
            default -> alert.metric();
        };
        String message = "%s alert resolved at %.1f%%, below the current %.1f%% threshold"
                .formatted(label, currentValue, currentThreshold);
        return create(nodeId, timestamp, AlertEventType.RESOLVED, alert.metric(), currentValue,
                currentThreshold, "info", message);
    }

    private static AlertEvent create(
            String nodeId,
            Instant timestamp,
            AlertEventType eventType,
            String metric,
            double value,
            double threshold,
            String severity,
            String message) {
        return new AlertEvent(
                nodeId,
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
