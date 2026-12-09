package com.example.hostmonitor;

import java.time.Instant;
import java.util.List;

public record Metrics(
        Instant timestamp,
        double cpuPercent,
        double memoryPercent,
        long memoryUsedBytes,
        long memoryTotalBytes,
        double swapPercent,
        long swapUsedBytes,
        long swapTotalBytes,
        String diskPath,
        double diskPercent,
        long diskUsedBytes,
        long diskTotalBytes,
        List<Double> loadAverage,
        int processCount,
        double uptimeSeconds) {}
