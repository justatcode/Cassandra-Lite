package com.example.hostmonitor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import org.springframework.stereotype.Repository;

@Repository
public class CassandraAlertEventStore implements AlertEventStore {
    private static final String COLUMNS =
            "event_date, event_id, node_id, event_timestamp, event_type, metric, value, "
                    + "threshold, severity, message";

    private final CqlSession session;
    private final PreparedStatement insert;
    private final PreparedStatement firstPage;
    private final PreparedStatement nextPage;

    public CassandraAlertEventStore(CqlSession session) {
        this.session = session;
        this.insert = session.prepare(
                "INSERT INTO alert_events (" + COLUMNS + ") "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "USING TTL ?");
        this.firstPage = session.prepare(
                "SELECT " + COLUMNS + " FROM alert_events WHERE event_date = ? LIMIT ?");
        this.nextPage = session.prepare(
                "SELECT " + COLUMNS
                        + " FROM alert_events WHERE event_date = ? AND event_id < ? LIMIT ?");
    }

    @Override
    public void write(List<AlertEvent> events, int retentionSeconds) {
        for (AlertEvent event : events) {
            session.execute(insert.bind(
                    event.eventDate(),
                    event.eventId(),
                    event.nodeId(),
                    event.eventTimestamp(),
                    event.eventType().name(),
                    event.metric(),
                    event.value(),
                    event.threshold(),
                    event.severity(),
                    event.message(),
                    retentionSeconds));
        }
    }

    @Override
    public List<AlertEvent> read(LocalDate date, UUID before, int limit) {
        var statement = before == null
                ? firstPage.bind(date, limit)
                : nextPage.bind(date, before, limit);
        List<AlertEvent> events = new ArrayList<>(limit);
        for (Row row : session.execute(statement)) {
            events.add(new AlertEvent(
                    row.getString("node_id"),
                    row.getLocalDate("event_date"),
                    row.getUuid("event_id"),
                    row.getInstant("event_timestamp"),
                    AlertEventType.valueOf(row.getString("event_type")),
                    row.getString("metric"),
                    row.getDouble("value"),
                    row.getDouble("threshold"),
                    row.getString("severity"),
                    row.getString("message")));
        }
        return List.copyOf(events);
    }
}
