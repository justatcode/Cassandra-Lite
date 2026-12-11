package com.example.hostmonitor;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class MonitorController {
    private final MonitorService monitorService;
    private final AlertRepository alertRepository;

    public MonitorController(MonitorService monitorService, AlertRepository alertRepository) {
        this.monitorService = monitorService;
         this.alertRepository = alertRepository;
    }

    @GetMapping("/metrics")
    public Metrics readMetrics() {
        return monitorService.latestMetrics();
    }

    @GetMapping("/alerts")
    public List<Alert> readAlerts() {
        return monitorService.activeAlerts();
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
