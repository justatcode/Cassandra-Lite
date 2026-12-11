package com.example.hostmonitor;

import org.springframework.data.cassandra.core.mapping.PrimaryKey;
import org.springframework.data.cassandra.core.mapping.Table;
import com.datastax.oss.driver.api.core.uuid.Uuids;
import java.util.UUID;

@Table("alerts")
public record AlertEntity(
    @PrimaryKey
    UUID id,
    String metric,
    double value,
    double threshold,
    String severity,
    String message
) {
    public static AlertEntity from(Alert alert) {
        return new AlertEntity(
            Uuids.timeBased(),
            alert.metric(),
            alert.value(),
            alert.threshold(),
            alert.severity(),
            alert.message()
        );
    }
}