package com.example.hostmonitor;

public record Thresholds(
        double cpuPercent,
        double memoryPercent,
        double diskPercent,
        double swapPercent) {
    public static Thresholds defaults() {
        return new Thresholds(85, 90, 90, 75);
    }
}
