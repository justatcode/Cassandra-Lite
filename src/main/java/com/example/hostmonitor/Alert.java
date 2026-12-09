package com.example.hostmonitor;

public record Alert(
        String metric,
        double value,
        double threshold,
        String severity,
        String message) {}
