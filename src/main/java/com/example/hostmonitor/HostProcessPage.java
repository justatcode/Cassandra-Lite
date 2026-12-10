package com.example.hostmonitor;

import java.util.List;

public record HostProcessPage(
        int offset, int limit, boolean hasMore, List<HostProcess> processes) {}
