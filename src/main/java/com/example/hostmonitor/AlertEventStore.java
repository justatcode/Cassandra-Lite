package com.example.hostmonitor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface AlertEventStore {
    void write(List<AlertEvent> events, int retentionSeconds);

    List<AlertEvent> read(LocalDate date, UUID before, int limit);
}
