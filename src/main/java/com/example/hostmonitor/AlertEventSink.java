package com.example.hostmonitor;

import java.util.List;

public interface AlertEventSink {
    void record(List<AlertEvent> events);
}
