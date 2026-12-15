package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ProcessHandleTerminatorTest {
    @Test
    void refusesToStopAProcessWhenItsStartTimeNoLongerMatches() {
        long currentProcessId = ProcessHandle.current().pid();
        long expectedStartTime = 1_760_000_000_000L;
        AtomicInteger identityReads = new AtomicInteger();
        ProcessIdentityProvider identityProvider = ignored ->
                OptionalLong.of(identityReads.incrementAndGet() == 1
                        ? expectedStartTime
                        : expectedStartTime + 1);
        ProcessHandleTerminator terminator = new ProcessHandleTerminator(identityProvider);

        assertThatThrownBy(() ->
                terminator.requestNormalTermination(currentProcessId, expectedStartTime))
                .isInstanceOfSatisfying(ProcessControlException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception.getMessage()).contains("process identity changed");
                });
        assertThat(identityReads.get()).isEqualTo(2);
        assertThat(ProcessHandle.current().isAlive()).isTrue();
    }

    @Test
    void refusesToStopAProcessWhenItsStartTimeCannotBeRead() {
        long currentProcessId = ProcessHandle.current().pid();
        ProcessIdentityProvider identityProvider = ignored -> OptionalLong.empty();
        ProcessHandleTerminator terminator = new ProcessHandleTerminator(identityProvider);

        assertThatThrownBy(() ->
                terminator.requestNormalTermination(currentProcessId, 1_760_000_000_000L))
                .isInstanceOfSatisfying(ProcessControlException.class, exception ->
                        assertThat(exception.status()).isEqualTo(HttpStatus.CONFLICT));
    }
}
