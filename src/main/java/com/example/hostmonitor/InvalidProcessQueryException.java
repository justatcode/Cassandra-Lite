package com.example.hostmonitor;

public final class InvalidProcessQueryException extends RuntimeException {
    public InvalidProcessQueryException(String message) {
        super(message);
    }
}
