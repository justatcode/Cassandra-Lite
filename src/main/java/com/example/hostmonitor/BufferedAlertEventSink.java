package com.example.hostmonitor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BufferedAlertEventSink implements AlertEventSink {
    private static final Logger LOGGER =
            Logger.getLogger(BufferedAlertEventSink.class.getName());
    private static final long INITIAL_RETRY_DELAY_MILLIS = 1_000;
    private static final long MAX_RETRY_DELAY_MILLIS = 60_000;
    private static final int MAX_RETENTION_DAYS = 3_650;

    private final AlertEventStore store;
    private final LinkedBlockingQueue<AlertEvent> queue;
    private final int batchSize;
    private final int retentionSeconds;
    private final AtomicLong droppedEvents = new AtomicLong();
    private final AtomicBoolean flushing = new AtomicBoolean();

    private volatile List<AlertEvent> retryBatch = List.of();
    private volatile Instant lastSuccessfulWrite;
    private volatile Instant lastFailure;
    private volatile String lastError;
    private volatile long retryDelayMillis = INITIAL_RETRY_DELAY_MILLIS;
    private volatile long nextAttemptMillis;

    public BufferedAlertEventSink(
            AlertEventStore store,
            @Value("${monitor.alert-history.queue-capacity:10000}") int queueCapacity,
            @Value("${monitor.alert-history.batch-size:100}") int batchSize,
            @Value("${monitor.alert-history.retention-days:90}") int retentionDays) {
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("alert history queue capacity must be positive");
        }
        if (batchSize < 1 || batchSize > queueCapacity) {
            throw new IllegalArgumentException(
                    "alert history batch size must be between 1 and queue capacity");
        }
        if (retentionDays < 1 || retentionDays > MAX_RETENTION_DAYS) {
            throw new IllegalArgumentException(
                    "alert history retention must be between 1 and 3650 days");
        }
        this.store = store;
        this.queue = new LinkedBlockingQueue<>(queueCapacity);
        this.batchSize = batchSize;
        this.retentionSeconds = Math.multiplyExact(retentionDays, 86_400);
    }

    @Override
    public void record(List<AlertEvent> events) {
        for (AlertEvent event : events) {
            if (!queue.offer(event)) {
                droppedEvents.incrementAndGet();
                LOGGER.severe("Alert history queue is full; an alert event was dropped");
            }
        }
    }

    @Scheduled(fixedDelayString = "${monitor.alert-history.flush-interval-ms:1000}")
    public void flushPending() {
        if (!flushing.compareAndSet(false, true)) {
            return;
        }
        try {
            flushOneBatch();
        } finally {
            flushing.set(false);
        }
    }

    private void flushOneBatch() {
        long now = System.currentTimeMillis();
        if (now < nextAttemptMillis) {
            return;
        }
        if (retryBatch.isEmpty()) {
            List<AlertEvent> batch = new ArrayList<>(batchSize);
            queue.drainTo(batch, batchSize);
            if (batch.isEmpty()) {
                return;
            }
            retryBatch = List.copyOf(batch);
        }

        try {
            store.write(retryBatch, retentionSeconds);
            lastSuccessfulWrite = Instant.now();
            retryBatch = List.of();
            lastError = null;
            retryDelayMillis = INITIAL_RETRY_DELAY_MILLIS;
            nextAttemptMillis = 0;
        } catch (RuntimeException exception) {
            lastFailure = Instant.now();
            lastError = exception.getClass().getSimpleName();
            nextAttemptMillis = now + retryDelayMillis;
            retryDelayMillis = Math.min(retryDelayMillis * 2, MAX_RETRY_DELAY_MILLIS);
            LOGGER.log(Level.SEVERE, "Could not persist alert history batch; it will be retried",
                    exception);
        }
    }

    public AlertPersistenceHealth health() {
        int pendingEvents = queue.size() + retryBatch.size();
        boolean degraded = pendingEvents > 0 || droppedEvents.get() > 0
                || lastError != null || flushing.get();
        return new AlertPersistenceHealth(
                degraded ? "degraded" : "healthy",
                pendingEvents,
                droppedEvents.get(),
                lastSuccessfulWrite,
                lastFailure,
                lastError);
    }
}
