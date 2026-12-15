package com.example.hostmonitor;

import java.util.List;
import java.util.OptionalLong;

import org.springframework.stereotype.Component;

import oshi.SystemInfo;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

@Component
public final class OshiProcessCollector
        implements ProcessCollector, ProcessIdentityProvider {
    private final OperatingSystem operatingSystem = new SystemInfo().getOperatingSystem();

    @Override
    public HostProcessPage listProcesses(int offset, int limit) {
        ProcessCollector.validateQuery(offset, limit);

        int requestedCount = offset + limit + 1;
        List<OSProcess> snapshot = operatingSystem.getProcesses(
                OperatingSystem.ProcessFiltering.VALID_PROCESS,
                OperatingSystem.ProcessSorting.PID_ASC,
                requestedCount);
        List<HostProcess> processes = snapshot.stream()
                .skip(offset)
                .limit(limit)
                .map(OshiProcessCollector::toHostProcess)
                .toList();
        boolean hasMore = snapshot.size() > offset + limit;
        return new HostProcessPage(offset, limit, hasMore, processes);
    }

    @Override
    public OptionalLong startTimeEpochMillis(long processId) {
        if (processId <= 0 || processId > Integer.MAX_VALUE) {
            return OptionalLong.empty();
        }
        OSProcess process = operatingSystem.getProcess((int) processId);
        return process == null
                ? OptionalLong.empty()
                : OptionalLong.of(process.getStartTime());
    }

    private static HostProcess toHostProcess(OSProcess process) {
        return new HostProcess(
                process.getProcessID(),
                process.getParentProcessID(),
                process.getName(),
                process.getState().name(),
                process.getThreadCount(),
                process.getResidentSetSize(),
                process.getVirtualSize(),
                process.getUpTime(),
                process.getStartTime(),
                process.getBitness());
    }
}
