package com.example.hostmonitor;

public final class InvalidThresholdException extends RuntimeException {
    public InvalidThresholdException(String message) {
        super(message);
    }
}
