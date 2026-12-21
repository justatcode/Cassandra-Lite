package com.example.hostmonitor;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Preserve Cassandra history and dispatch mail independently of the sampling thread. */
@Component
@Primary
@ConditionalOnProperty(name = "monitor.email.enabled", havingValue = "true")
public class EmailAlertSink implements AlertEventSink, DisposableBean {
    private static final Logger LOG = Logger.getLogger(EmailAlertSink.class.getName());
    private final BufferedAlertEventSink history;
    private final JavaMailSender mail;
    private final String from;
    private final String to;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(
            1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(128),
            task -> {
                Thread thread = new Thread(task, "host-alert-mail");
                thread.setDaemon(true);
                return thread;
            }, (task, executor) -> LOG.warning("Email queue full or closed. Alert email dropped."));

    public EmailAlertSink(BufferedAlertEventSink history, JavaMailSender mail,
            @Value("${monitor.email.from}") String from,
            @Value("${monitor.email.to}") String to) {
        this.history = history;
        this.mail = mail;
        this.from = from;
        this.to = to;
    }

    @Override
    public void record(List<AlertEvent> events) {
        history.record(events);
        for (AlertEvent event : events) {
            worker.execute(() -> send(event));
        }
    }

    private void send(AlertEvent event) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("[Cassandra Lite] " + event.eventType() + " | " + event.metric());
            message.setText("""
                    %s

                    Node: %s
                    Reading: %.2f%%
                    Threshold: %.2f%%
                    Time (UTC): %s
                    Event: %s
                    """.formatted(event.message(), event.nodeId(), event.value(), event.threshold(),
                            event.eventTimestamp(), event.eventId()));
            mail.send(message);
        } catch (RuntimeException failure) {
            LOG.warning("Email failed for event " + event.eventId() + " ("
                    + failure.getClass().getSimpleName() + "). Check SMTP settings.");
        }
    }

    @Override
    public void destroy() throws InterruptedException {
        worker.shutdown();
        if (!worker.awaitTermination(5, TimeUnit.SECONDS)) worker.shutdownNow();
    }
}
