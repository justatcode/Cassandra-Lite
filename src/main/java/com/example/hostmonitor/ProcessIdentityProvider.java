package com.example.hostmonitor;

import java.util.OptionalLong;

public interface ProcessIdentityProvider {
    OptionalLong startTimeEpochMillis(long processId);
}
