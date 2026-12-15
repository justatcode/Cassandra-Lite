package com.example.hostmonitor;

public record HostProcess(
        int processId,
        int parentProcessId,
        String name,
        String state,
        int threadCount,
        long residentMemoryBytes,
        long virtualMemoryBytes,
        long uptimeMillis,
        long startTimeEpochMillis,
        int bitness) {}
