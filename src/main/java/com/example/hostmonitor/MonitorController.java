package com.example.hostmonitor;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class MonitorController {
    private static final String DEFAULT_PROCESS_OFFSET = "0";
    private static final String DEFAULT_PROCESS_LIMIT = "50";

    private final MonitorService monitorService;
    private final AlertRepository alertRepository;
    private final ProcessCollector processCollector;

    public MonitorController(
            MonitorService monitorService,
            AlertRepository alertRepository,
            ProcessCollector processCollector) {
        this.monitorService = monitorService;
        this.alertRepository = alertRepository;
        this.processCollector = processCollector;
    }

    @GetMapping("/metrics")
    public Metrics readMetrics() {
        return monitorService.latestMetrics();
    }

    @GetMapping("/alerts")
    public List<Alert> readAlerts() {
        return monitorService.activeAlerts();
    }

    @GetMapping("/processes")
    public HostProcessPage readProcesses(
            @RequestParam(defaultValue = DEFAULT_PROCESS_OFFSET) int offset,
            @RequestParam(defaultValue = DEFAULT_PROCESS_LIMIT) int limit) {
        ProcessCollector.validateQuery(offset, limit);
        return processCollector.listProcesses(offset, limit);
    }

    @GetMapping("/config")
    public Thresholds readConfig() {
        return monitorService.currentThresholds();
    }

    @PatchMapping("/config")
    public Thresholds updateConfig(@RequestBody JsonNode patch) {
        return monitorService.updateThresholds(patch);
    }

    @GetMapping("/alerts/history")
    public List<AlertEntity> readCassandraAlerts() {
        return alertRepository.findAll();
    }
}
