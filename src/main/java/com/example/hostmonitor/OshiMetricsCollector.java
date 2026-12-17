package com.example.hostmonitor;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.VirtualMemory;
import oshi.software.os.OperatingSystem;

@Component
public final class OshiMetricsCollector implements MetricsCollector {
    private final SystemInfo systemInfo = new SystemInfo();
    private final Path diskPath;

    public OshiMetricsCollector(@Value("${monitor.disk.path:/}") String diskPath) {
        this.diskPath = Path.of(diskPath);
    }

    @Override
    public Metrics collect() {
        HardwareAbstractionLayer hardware = systemInfo.getHardware();
        CentralProcessor processor = hardware.getProcessor();
        GlobalMemory memory = hardware.getMemory();
        VirtualMemory swap = memory.getVirtualMemory();
        OperatingSystem operatingSystem = systemInfo.getOperatingSystem();

        long memoryTotal = memory.getTotal();
        long memoryUsed = Math.max(0, memoryTotal - memory.getAvailable());
        long swapTotal = swap.getSwapTotal();
        long swapUsed = swap.getSwapUsed();
        DiskUsage disk = readDiskUsage();
        double[] averages = processor.getSystemLoadAverage(3);

        return new Metrics(
                Instant.now(),
                percentage(processor.getSystemCpuLoad(1000L)) * 100,
                percentage(memoryUsed, memoryTotal),
                memoryUsed,
                memoryTotal,
                percentage(swapUsed, swapTotal),
                swapUsed,
                swapTotal,
                disk.path(),
                percentage(disk.usedBytes(), disk.totalBytes()),
                disk.usedBytes(),
                disk.totalBytes(),
                normalizeLoadAverage(averages),
                operatingSystem.getProcessCount(),
                operatingSystem.getSystemUptime());
    }

    private DiskUsage readDiskUsage() {
        try {
            FileStore store = Files.getFileStore(diskPath);
            long total = store.getTotalSpace();
            long used = Math.max(0, total - store.getUsableSpace());
            return new DiskUsage(diskPath.toString(), used, total);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not read filesystem usage for " + diskPath, exception);
        }
    }

    static double percentage(long used, long total) {
        return total <= 0 ? 0 : percentage((double) used / total) * 100;
    }

    private static double percentage(double fraction) {
        if (!Double.isFinite(fraction)) {
            return 0;
        }
        return Math.max(0, Math.min(1, fraction));
    }

    private static List<Double> normalizeLoadAverage(double[] averages) {
        if (averages.length < 3
                || Arrays.stream(averages).limit(3)
                        .anyMatch(value -> !Double.isFinite(value) || value < 0)) {
            return null;
        }
        return Arrays.stream(averages).limit(3).boxed().toList();
    }

    private record DiskUsage(String path, long usedBytes, long totalBytes) {}
}
