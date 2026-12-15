package com.example.hostmonitor;

public interface ProcessTerminator {
    ProcessStopResult requestNormalTermination(long processId, long expectedStartTimeEpochMillis);
}
