package com.example.hostmonitor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public final class ProcessControlService {
    private static final int MINIMUM_TOKEN_LENGTH = 32;
    private static final String BEARER_PREFIX = "Bearer ";

    private final String token;
    private final ProcessTerminator processTerminator;

    public ProcessControlService(
            @Value("${monitor.process-control-token:}") String token,
            ProcessTerminator processTerminator) {
        this.token = token;
        this.processTerminator = processTerminator;
    }

    public ProcessStopResult stop(
            long processId, Long startTimeEpochMillis, String authorization) {
        if (token.isBlank() || token.length() < MINIMUM_TOKEN_LENGTH) {
            throw new ProcessControlException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "process control is disabled; set PROCESS_CONTROL_TOKEN to a random value of at least 32 characters");
        }
        if (!isAuthorized(authorization)) {
            throw new ProcessControlException(
                    HttpStatus.UNAUTHORIZED, "a valid bearer token is required");
        }
        if (processId <= 0) {
            throw new ProcessControlException(
                    HttpStatus.BAD_REQUEST, "processId must be greater than 0");
        }
        if (startTimeEpochMillis == null || startTimeEpochMillis <= 0) {
            throw new ProcessControlException(
                    HttpStatus.BAD_REQUEST, "start_time_epoch_millis must be greater than 0");
        }
        if (processId == 1 || processId == ProcessHandle.current().pid()) {
            throw new ProcessControlException(
                    HttpStatus.FORBIDDEN, "stopping PID 1 or the monitor process is not allowed");
        }
        return processTerminator.requestNormalTermination(processId, startTimeEpochMillis);
    }

    private boolean isAuthorized(String authorization) {
        if (authorization == null
                || authorization.length() <= BEARER_PREFIX.length()
                || !authorization.regionMatches(
                        true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return false;
        }

        byte[] expected = token.getBytes(StandardCharsets.UTF_8);
        byte[] provided = authorization.substring(BEARER_PREFIX.length())
                .getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, provided);
    }
}
