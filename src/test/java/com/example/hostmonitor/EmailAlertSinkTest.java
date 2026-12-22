package com.example.hostmonitor;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailAlertSinkTest {
    @Test
    void preservesHistoryAndSendsOneMessagePerTransition() throws Exception {
        var history = mock(BufferedAlertEventSink.class);
        var smtp = mock(JavaMailSender.class);
        var sink = new EmailAlertSink(history, smtp, "monitor@example.org", "ops@example.org");
        var alert = new Alert("cpu", 94, 85, "high", "High CPU");
        var now = Instant.now();
        var events = List.of(AlertEvent.triggered(now, alert),
                AlertEvent.resolved(now.plusSeconds(10), alert, 40, 85));
        sink.record(events);
        sink.record(List.of());
        sink.destroy();
        verify(history).record(events);
        var messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp, times(2)).send(messages.capture());
        assertTrue(messages.getAllValues().get(0).getSubject().contains("TRIGGERED"));
        assertTrue(messages.getAllValues().get(1).getSubject().contains("RESOLVED"));
        assertArrayEquals(new String[]{"ops@example.org"}, messages.getValue().getTo());
    }
}
