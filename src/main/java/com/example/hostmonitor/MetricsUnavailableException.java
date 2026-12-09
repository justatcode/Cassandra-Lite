package com.example.hostmonitor;

public final class MetricsUnavailableException extends RuntimeException {
    public MetricsUnavailableException() {
        super("Metrics are not available yet");
    }
}
