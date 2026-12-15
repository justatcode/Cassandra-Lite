package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class OshiProcessIdentityTest {
    @Test
    void reportsStartTimeForTheCurrentProcess() {
        OshiProcessCollector collector = new OshiProcessCollector();
        OptionalLong startTime =
                collector.startTimeEpochMillis(ProcessHandle.current().pid());

        assertThat(startTime.isPresent()).isTrue();
        assertThat(startTime.getAsLong()).isPositive();
    }
}
