package com.example.hostmonitor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MonitorService {
    private static final Logger LOGGER = Logger.getLogger(MonitorService.class.getName());
    private static final Set<String> CONFIGURABLE_METRICS =
            Set.of("cpu_percent", "memory_percent", "disk_percent", "swap_percent");

    private final MetricsCollector collector;
    private final AlertEventSink alertEventSink;
    private final AlertAdvisor alertAdvisor;
    private final String nodeId;
    private final AtomicReference<Metrics> metrics = new AtomicReference<>();
    private final AtomicReference<Thresholds> thresholds =
            new AtomicReference<>(Thresholds.defaults());
    private Map<String, Alert> previousAlerts = Map.of();

    public MonitorService(
            MetricsCollector collector,
            AlertEventSink alertEventSink,
            AlertAdvisor alertAdvisor,
            @Value("${monitor.node-id:localhost}") String nodeId) {
        this.collector = collector;
        this.alertEventSink = alertEventSink;
        this.alertAdvisor = alertAdvisor;
        this.nodeId = nodeId;
    }

    @PostConstruct
    public void sampleAtStartup() {
        sampleNow();
    }

    @Scheduled(fixedDelayString = "${monitor.interval-seconds:5}", timeUnit = TimeUnit.SECONDS)
    public synchronized void sampleNow() {
        try {
            Metrics currentMetrics = collector.collect();
            Thresholds currentThresholds = thresholds.get();
            List<Alert> alerts = evaluateAlerts(currentMetrics, currentThresholds);
            metrics.set(currentMetrics);
            recordAlertTransitions(currentMetrics, alerts, currentThresholds);
        } catch (RuntimeException exception) {
            metrics.set(null);
            LOGGER.log(Level.WARNING, "Could not collect host metrics", exception);
        }
    }

    public Metrics latestMetrics() {
        Metrics latest = metrics.get();
        if (latest == null) {
            throw new MetricsUnavailableException();
        }
        return latest;
    }

    public Metrics currentMetricsOrNull() {
        return metrics.get();
    }

    public Thresholds currentThresholds() {
        return thresholds.get();
    }

    public synchronized Thresholds updateThresholds(JsonNode patch) {
        if (patch == null || !patch.isObject()) {
            throw new InvalidThresholdException("request body must be a JSON object");
        }

        Thresholds current = thresholds.get();
        double cpu = current.cpuPercent();
        double memory = current.memoryPercent();
        double disk = current.diskPercent();
        double swap = current.swapPercent();

        Iterator<Map.Entry<String, JsonNode>> fields = patch.properties().iterator();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String name = field.getKey();
            JsonNode value = field.getValue();
            if (!CONFIGURABLE_METRICS.contains(name)) {
                throw new InvalidThresholdException("unknown threshold: " + name);
            }
            if (!value.isNumber()) {
                throw new InvalidThresholdException(name + " must be a number");
            }
            double threshold = value.doubleValue();
            if (!Double.isFinite(threshold) || threshold <= 0 || threshold > 100) {
                throw new InvalidThresholdException(
                        name + " must be greater than 0 and at most 100");
            }

            switch (name) {
                case "cpu_percent" -> cpu = threshold;
                case "memory_percent" -> memory = threshold;
                case "disk_percent" -> disk = threshold;
                case "swap_percent" -> swap = threshold;
                default -> throw new IllegalStateException("validated threshold was not handled");
            }
        }

        Thresholds updated = new Thresholds(cpu, memory, disk, swap);
        thresholds.set(updated);
        return updated;
    }

    public List<Alert> activeAlerts() {
        Metrics currentMetrics = latestMetrics();
        return evaluateAlerts(currentMetrics, thresholds.get());
    }

    private void recordAlertTransitions(
            Metrics currentMetrics, List<Alert> currentAlerts, Thresholds currentThresholds) {
        Map<String, Alert> currentByMetric = new LinkedHashMap<>();
        for (Alert alert : currentAlerts) {
            currentByMetric.put(alert.metric(), alert);
        }

        List<AlertEvent> events = new ArrayList<>();
        for (Map.Entry<String, Alert> entry : previousAlerts.entrySet()) {
            Alert current = currentByMetric.get(entry.getKey());
            Alert previous = entry.getValue();
            if (current == null) {
                events.add(AlertEvent.resolved(
                        currentMetrics.timestamp(),
                        previous,
                        currentMetricsValue(currentMetrics, entry.getKey()),
                        thresholdFor(currentThresholds, entry.getKey()),
                        nodeId));
            }
        }
        for (Alert current : currentAlerts) {
            Alert previous = previousAlerts.get(current.metric());
            if (previous == null) {
                events.add(AlertEvent.triggered(currentMetrics.timestamp(), current, nodeId));
            }
        }

        previousAlerts = currentByMetric;
        if (!events.isEmpty()) {
            try {
                alertEventSink.record(List.copyOf(events));
            } catch (RuntimeException exception) {
                LOGGER.log(Level.SEVERE, "Could not queue alert history events", exception);
            }
            for (AlertEvent event : events) {
                if (event.eventType() == AlertEventType.TRIGGERED) {
                    try {
                        alertAdvisor.submit(event);
                    } catch (RuntimeException exception) {
                        LOGGER.log(Level.WARNING, "Could not queue AI alert advice", exception);
                    }
                }
            }
        }
    }

    private static List<Alert> evaluateAlerts(Metrics metrics, Thresholds thresholds) {
        List<Alert> alerts = new ArrayList<>();
        addAlert(alerts, "cpu_percent", metrics.cpuPercent(), thresholds.cpuPercent(), "CPU");
        addAlert(alerts, "memory_percent", metrics.memoryPercent(),
                thresholds.memoryPercent(), "Memory");
        addAlert(alerts, "disk_percent", metrics.diskPercent(), thresholds.diskPercent(), "Disk");
        addAlert(alerts, "swap_percent", metrics.swapPercent(), thresholds.swapPercent(), "Swap");
        return List.copyOf(alerts);
    }

    private static double currentMetricsValue(Metrics metrics, String metric) {
        return switch (metric) {
            case "cpu_percent" -> metrics.cpuPercent();
            case "memory_percent" -> metrics.memoryPercent();
            case "disk_percent" -> metrics.diskPercent();
            case "swap_percent" -> metrics.swapPercent();
            default -> throw new IllegalArgumentException("unknown alert metric: " + metric);
        };
    }

    private static double thresholdFor(Thresholds thresholds, String metric) {
        return switch (metric) {
            case "cpu_percent" -> thresholds.cpuPercent();
            case "memory_percent" -> thresholds.memoryPercent();
            case "disk_percent" -> thresholds.diskPercent();
            case "swap_percent" -> thresholds.swapPercent();
            default -> throw new IllegalArgumentException("unknown alert metric: " + metric);
        };
    }

    private static void addAlert(
            List<Alert> alerts, String metric, double value, double threshold, String label) {
        if (value >= threshold) {
            String message = "%s utilization is %.1f%%, at or above the %.1f%% threshold"
                    .formatted(label, value, threshold);
            alerts.add(new Alert(metric, value, threshold, "warning", message));
        }
    }
}