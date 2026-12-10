package com.example.hostmonitor;

import org.springframework.http.HttpStatus;

public final class ProcessControlException extends RuntimeException {
    private final HttpStatus status;

    public ProcessControlException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
