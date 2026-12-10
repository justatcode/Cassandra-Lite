package com.example.hostmonitor;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
    private final ProcessControlService processControlService;

    public MonitorController(
            MonitorService monitorService,
            AlertRepository alertRepository,
            ProcessCollector processCollector,
            ProcessControlService processControlService) {
        this.monitorService = monitorService;
        this.alertRepository = alertRepository;
        this.processCollector = processCollector;
        this.processControlService = processControlService;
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

    @PostMapping("/processes/{processId}/stop")
    public ResponseEntity<ProcessStopResult> stopProcess(
            @PathVariable long processId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
                    String authorization) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(processControlService.stop(processId, authorization));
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
