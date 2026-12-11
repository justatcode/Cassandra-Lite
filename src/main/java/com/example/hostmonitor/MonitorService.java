package com.example.hostmonitor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PostConstruct;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MonitorService {
    private static final Logger LOGGER = Logger.getLogger(MonitorService.class.getName());
    private static final Set<String> CONFIGURABLE_METRICS =
            Set.of("cpu_percent", "memory_percent", "disk_percent", "swap_percent");

    private final MetricsCollector collector;
    private final AlertRepository alertRepository; // Added for Cassandra storage
    private final AtomicReference<Metrics> metrics = new AtomicReference<>();
    private final AtomicReference<Thresholds> thresholds =
            new AtomicReference<>(Thresholds.defaults());

    // Updated constructor to inject AlertRepository
    public MonitorService(MetricsCollector collector, AlertRepository alertRepository) {
        this.collector = collector;
        this.alertRepository = alertRepository;
    }

    @PostConstruct
    public void sampleAtStartup() {
        sampleNow();
    }

    @Scheduled(fixedDelayString = "${monitor.interval-seconds:5}", timeUnit = TimeUnit.SECONDS)
    public void sampleNow() {
        try {
            metrics.set(collector.collect());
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
        Thresholds currentThresholds = thresholds.get();
        List<Alert> alerts = new ArrayList<>();
        
        addAlert(alerts, "cpu_percent", currentMetrics.cpuPercent(),
                currentThresholds.cpuPercent(), "CPU");
        addAlert(alerts, "memory_percent", currentMetrics.memoryPercent(),
                currentThresholds.memoryPercent(), "Memory");
        addAlert(alerts, "disk_percent", currentMetrics.diskPercent(),
                currentThresholds.diskPercent(), "Disk");
        addAlert(alerts, "swap_percent", currentMetrics.swapPercent(),
                currentThresholds.swapPercent(), "Swap");

        // Automatically save each generated alert into Cassandra
        for (Alert alert : alerts) {
            try {
                alertRepository.save(AlertEntity.from(alert));
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Failed to save alert to Cassandra", e);
            }
        }

        return alerts;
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