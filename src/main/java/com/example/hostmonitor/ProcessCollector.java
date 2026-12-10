package com.example.hostmonitor;

public interface ProcessCollector {
    int MAX_LIMIT = 100;
    int MAX_OFFSET = 10_000;

    static void validateQuery(int offset, int limit) {
        if (offset < 0 || offset > MAX_OFFSET) {
            throw new InvalidProcessQueryException(
                    "offset must be between 0 and " + MAX_OFFSET);
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidProcessQueryException(
                    "limit must be between 1 and " + MAX_LIMIT);
        }
    }

    HostProcessPage listProcesses(int offset, int limit);
}
