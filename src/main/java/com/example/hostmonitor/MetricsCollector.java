package com.example.hostmonitor;

@FunctionalInterface
public interface MetricsCollector {
    Metrics collect();
}
