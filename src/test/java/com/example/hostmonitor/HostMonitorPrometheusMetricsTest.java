package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class HostMonitorPrometheusMetricsTest {
    @Test
    void exportsMetricsThresholdsAndActiveAlertsWithTheNodeId() {
        Metrics sample = new Metrics(
                Instant.parse("2026-01-01T00:00:00Z"),
                91,
                60,
                60,
                100,
                10,
                1,
                10,
                "/host",
                40,
                40,
                100,
                List.of(1.0, 0.5, 0.25),
                12,
                600);
        MonitorService monitor = new MonitorService(
                () -> sample, events -> {}, event -> {}, "rack-a-host-1");
        monitor.sampleNow();

        HostMonitorPrometheusMetrics exporter =
                new HostMonitorPrometheusMetrics(monitor, "rack-a-host-1", "127.0.0.1", 9400, false);
        String exposition = exporter.metricsText();

        assertThat(exposition)
                .contains("# TYPE host_monitor_cpu_percent gauge")
                .contains("host_monitor_cpu_percent{node_id=\"rack-a-host-1\"} 91.000000")
                .contains("host_monitor_load_average{node_id=\"rack-a-host-1\",period=\"5m\"} 0.500000")
                .contains("host_monitor_threshold_percent{node_id=\"rack-a-host-1\",metric=\"cpu_percent\"} 85.000000")
                .contains("host_monitor_alert_active{node_id=\"rack-a-host-1\",metric=\"cpu_percent\"} 1.000000")
                .contains("host_monitor_alert_active{node_id=\"rack-a-host-1\",metric=\"memory_percent\"} 0.000000");
    }

    @Test
    void escapesNodeIdsInPrometheusLabels() {
        MonitorService monitor = new MonitorService(
                () -> null, events -> {}, event -> {}, "node");
        HostMonitorPrometheusMetrics exporter =
                new HostMonitorPrometheusMetrics(monitor, "host\"one\\two", "127.0.0.1", 9400, false);

        assertThat(exporter.metricsText())
                .contains("node_id=\"host\\\"one\\\\two\"");
    }
}
