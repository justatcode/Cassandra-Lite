package com.example.hostmonitor;

public final class InvalidHistoryQueryException extends RuntimeException {
    public InvalidHistoryQueryException(String message) {
        super(message);
    }
}
