package com.example.hostmonitor;

public record AlertAdviceStatus(
        boolean enabled, String status, long droppedRequests, AlertAdvice latest) {}
