package com.example.hostmonitor;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public final class HostMonitorPrometheusMetrics {
    private static final String METRICS_CONTENT_TYPE =
            "text/plain; version=0.0.4; charset=utf-8";
    private static final List<String> ALERT_METRICS =
            List.of("cpu_percent", "memory_percent", "disk_percent", "swap_percent");

    private final MonitorService monitorService;
    private final String nodeId;
    private final String bindHost;
    private final int port;
    private final boolean enabled;

    private HttpServer server;
    private ExecutorService executor;

    public HostMonitorPrometheusMetrics(
            MonitorService monitorService,
            @Value("${monitor.node-id:localhost}") String nodeId,
            @Value("${monitor.prometheus.host:127.0.0.1}") String bindHost,
            @Value("${monitor.prometheus.port:9400}") int port,
            @Value("${monitor.prometheus.enabled:true}") boolean enabled) {
        if (nodeId == null || nodeId.isBlank()) {
            throw new IllegalArgumentException("MONITOR_NODE_ID must not be blank");
        }
        this.monitorService = monitorService;
        this.nodeId = nodeId;
        this.bindHost = bindHost;
        this.port = port;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!enabled || server != null) {
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(bindHost, port), 0);
            executor = Executors.newFixedThreadPool(2, task -> {
                Thread thread = new Thread(task, "host-monitor-prometheus");
                thread.setDaemon(true);
                return thread;
            });
            server.setExecutor(executor);
            server.createContext("/metrics", this::serveMetrics);
            server.createContext("/health", this::serveHealth);
            server.start();
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not start the Prometheus endpoint on %s:%d"
                            .formatted(bindHost, port),
                    exception);
        }
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    String metricsText() {
        StringBuilder output = new StringBuilder();
        Set<String> declaredMetrics = new HashSet<>();
        Metrics metrics = monitorService.currentMetricsOrNull();

        writeGauge(output, declaredMetrics, "host_monitor_cpu_percent",
                "CPU utilization in percent", nodeLabels(), value(metrics, Metrics::cpuPercent));
        writeGauge(output, declaredMetrics, "host_monitor_memory_percent",
                "Memory utilization in percent", nodeLabels(),
                value(metrics, Metrics::memoryPercent));
        writeGauge(output, declaredMetrics, "host_monitor_memory_used_bytes",
                "Used physical memory in bytes", nodeLabels(),
                value(metrics, Metrics::memoryUsedBytes));
        writeGauge(output, declaredMetrics, "host_monitor_memory_total_bytes",
                "Total physical memory in bytes", nodeLabels(),
                value(metrics, Metrics::memoryTotalBytes));
        writeGauge(output, declaredMetrics, "host_monitor_swap_percent",
                "Swap utilization in percent", nodeLabels(), value(metrics, Metrics::swapPercent));
        writeGauge(output, declaredMetrics, "host_monitor_swap_used_bytes",
                "Used swap in bytes", nodeLabels(), value(metrics, Metrics::swapUsedBytes));
        writeGauge(output, declaredMetrics, "host_monitor_swap_total_bytes",
                "Total swap in bytes", nodeLabels(), value(metrics, Metrics::swapTotalBytes));
        writeGauge(output, declaredMetrics, "host_monitor_disk_percent",
                "Root filesystem utilization in percent", nodeLabels(),
                value(metrics, Metrics::diskPercent));
        writeGauge(output, declaredMetrics, "host_monitor_disk_used_bytes",
                "Used root filesystem space in bytes", nodeLabels(),
                value(metrics, Metrics::diskUsedBytes));
        writeGauge(output, declaredMetrics, "host_monitor_disk_total_bytes",
                "Total root filesystem space in bytes", nodeLabels(),
                value(metrics, Metrics::diskTotalBytes));
        writeGauge(output, declaredMetrics, "host_monitor_process_count",
                "Number of processes visible to the monitor", nodeLabels(),
                value(metrics, Metrics::processCount));
        writeGauge(output, declaredMetrics, "host_monitor_uptime_seconds",
                "System uptime in seconds", nodeLabels(),
                value(metrics, Metrics::uptimeSeconds));
        writeGauge(output, declaredMetrics, "host_monitor_sample_timestamp_seconds",
                "Timestamp of the latest metric sample in Unix seconds", nodeLabels(),
                metrics == null ? Double.NaN
                        : metrics.timestamp().getEpochSecond()
                                + metrics.timestamp().getNano() / 1_000_000_000.0);

        List<Double> loadAverage = metrics == null ? null : metrics.loadAverage();
        for (int index = 0; index < 3; index++) {
            double load = loadAverage == null || loadAverage.size() <= index
                    ? Double.NaN
                    : loadAverage.get(index);
            writeGauge(output, declaredMetrics, "host_monitor_load_average",
                    "System load average", nodeLabels("period", List.of("1m", "5m", "15m").get(index)),
                    load);
        }

        Thresholds thresholds = monitorService.currentThresholds();
        writeThreshold(output, declaredMetrics, "cpu_percent", thresholds.cpuPercent());
        writeThreshold(output, declaredMetrics, "memory_percent", thresholds.memoryPercent());
        writeThreshold(output, declaredMetrics, "disk_percent", thresholds.diskPercent());
        writeThreshold(output, declaredMetrics, "swap_percent", thresholds.swapPercent());

        Set<String> activeMetrics = new HashSet<>();
        if (metrics != null) {
            try {
                monitorService.activeAlerts().forEach(alert -> activeMetrics.add(alert.metric()));
            } catch (MetricsUnavailableException ignored) {
                // A concurrent sampling failure makes the alert state unknown for this scrape.
            }
        }
        for (String metric : ALERT_METRICS) {
            writeGauge(output, declaredMetrics, "host_monitor_alert_active",
                    "Whether an alert is active, as 1 or 0",
                    nodeLabels("metric", metric),
                    activeMetrics.contains(metric) ? 1 : 0);
        }
        return output.toString();
    }

    private void serveMetrics(HttpExchange exchange) throws IOException {
        if (!isGetRequest(exchange)) {
            send(exchange, 405, "text/plain; charset=utf-8", "GET required\n");
            return;
        }
        if (!exchange.getRequestURI().getPath().equals("/metrics")) {
            send(exchange, 404, "text/plain; charset=utf-8", "Not found\n");
            return;
        }
        send(exchange, 200, METRICS_CONTENT_TYPE, metricsText());
    }

    private void serveHealth(HttpExchange exchange) throws IOException {
        if (!isGetRequest(exchange)) {
            send(exchange, 405, "text/plain; charset=utf-8", "GET required\n");
            return;
        }
        if (!exchange.getRequestURI().getPath().equals("/health")) {
            send(exchange, 404, "text/plain; charset=utf-8", "Not found\n");
            return;
        }
        boolean healthy = monitorService.currentMetricsOrNull() != null;
        send(exchange, healthy ? 200 : 503, "text/plain; charset=utf-8",
                healthy ? "UP\n" : "DOWN\n");
    }

    private Map<String, String> nodeLabels() {
        return nodeLabels(null, null);
    }

    private Map<String, String> nodeLabels(String key, String value) {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("node_id", nodeId);
        if (key != null) {
            labels.put(key, value);
        }
        return labels;
    }

    private void writeThreshold(
            StringBuilder output, Set<String> declaredMetrics, String metric, double value) {
        writeGauge(output, declaredMetrics, "host_monitor_threshold_percent",
                "Configured alert threshold in percent", nodeLabels("metric", metric), value);
    }

    private static void writeGauge(
            StringBuilder output,
            Set<String> declaredMetrics,
            String name,
            String help,
            Map<String, String> labels,
            double value) {
        if (declaredMetrics.add(name)) {
            output.append("# HELP ").append(name).append(' ').append(help).append('\n');
            output.append("# TYPE ").append(name).append(" gauge\n");
        }
        output.append(name).append('{');
        boolean first = true;
        for (Map.Entry<String, String> label : labels.entrySet()) {
            if (!first) {
                output.append(',');
            }
            output.append(label.getKey())
                    .append("=\"")
                    .append(escapeLabelValue(label.getValue()))
                    .append('"');
            first = false;
        }
        output.append("} ").append(format(value)).append('\n');
    }

    private static String escapeLabelValue(String value) {
        return value.replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\"", "\\\"");
    }

    private static String format(double value) {
        return Double.isFinite(value)
                ? String.format(java.util.Locale.ROOT, "%.6f", value)
                : "NaN";
    }

    private static double value(
            Metrics metrics, java.util.function.ToDoubleFunction<Metrics> field) {
        return metrics == null ? Double.NaN : field.applyAsDouble(metrics);
    }

    private static boolean isGetRequest(HttpExchange exchange) {
        return "GET".equalsIgnoreCase(exchange.getRequestMethod());
    }

    private static void send(
            HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var responseBody = exchange.getResponseBody()) {
            responseBody.write(bytes);
        }
    }
}
