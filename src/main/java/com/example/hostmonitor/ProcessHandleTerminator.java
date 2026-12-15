package com.example.hostmonitor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public final class ProcessHandleTerminator implements ProcessTerminator {
    private final ProcessIdentityProvider processIdentityProvider;

    public ProcessHandleTerminator(ProcessIdentityProvider processIdentityProvider) {
        this.processIdentityProvider = processIdentityProvider;
    }

    @Override
    public ProcessStopResult requestNormalTermination(
            long processId, long expectedStartTimeEpochMillis) {
        try {
            ProcessHandle process = ProcessHandle.of(processId)
                    .orElseThrow(() -> new ProcessControlException(
                            HttpStatus.NOT_FOUND, "process was not found"));
            if (!process.isAlive()) {
                throw new ProcessControlException(
                        HttpStatus.NOT_FOUND, "process is no longer running");
            }
            verifyProcessIdentity(processId, expectedStartTimeEpochMillis);
            if (!process.supportsNormalTermination()) {
                throw new ProcessControlException(
                        HttpStatus.NOT_IMPLEMENTED,
                        "normal process termination is not supported on this platform");
            }
            verifyProcessIdentity(processId, expectedStartTimeEpochMillis);
            if (!process.isAlive()) {
                throw new ProcessControlException(
                        HttpStatus.NOT_FOUND, "process is no longer running");
            }
            if (!process.destroy()) {
                throw new ProcessControlException(
                        HttpStatus.CONFLICT,
                        "termination was not requested; the process may have exited or access was denied");
            }
            return new ProcessStopResult(processId, "termination_requested");
        } catch (SecurityException exception) {
            throw new ProcessControlException(
                    HttpStatus.FORBIDDEN, "the operating system denied process termination");
        } catch (UnsupportedOperationException exception) {
            throw new ProcessControlException(
                    HttpStatus.NOT_IMPLEMENTED, "process termination is not supported");
        }
    }

    private void verifyProcessIdentity(long processId, long expectedStartTimeEpochMillis) {
        var actualStartTime = processIdentityProvider.startTimeEpochMillis(processId);
        if (actualStartTime.isEmpty()) {
            throw new ProcessControlException(
                    HttpStatus.CONFLICT,
                    "the process identity could not be verified; refresh the process list and retry");
        }
        if (actualStartTime.getAsLong() != expectedStartTimeEpochMillis) {
            throw new ProcessControlException(
                    HttpStatus.CONFLICT,
                    "the process identity changed; refresh the process list and retry");
        }
    }
}
