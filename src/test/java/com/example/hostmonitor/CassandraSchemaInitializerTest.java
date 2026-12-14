package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.servererrors.InvalidQueryException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class CassandraSchemaInitializerTest {
    @Test
    void bundledSchemaCreatesTheConfiguredKeyspaceAndAlertsTable() throws IOException {
        String schema = new String(
                new ClassPathResource("db/cassandra/schema.cql")
                        .getInputStream()
                        .readAllBytes(),
                StandardCharsets.UTF_8);

        List<String> statements =
                CassandraSchemaInitializer.schemaStatements(schema, "monitor_test");

        assertThat(statements).hasSize(2);
        assertThat(statements.get(0))
                .contains("CREATE KEYSPACE IF NOT EXISTS monitor_test")
                .contains("'replication_factor': 1");
        assertThat(statements.get(1))
                .contains("CREATE TABLE IF NOT EXISTS monitor_test.alerts")
                .contains("id uuid PRIMARY KEY")
                .contains("message text");
    }

    @Test
    void rejectsKeyspaceNamesThatCouldChangeTheSchemaStatement() {
        assertThatThrownBy(() ->
                CassandraSchemaInitializer.schemaStatements(
                        "CREATE KEYSPACE ${keyspace};", "x;DROP"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simple Cassandra identifier");
    }

    @Test
    void failsWithSetupInstructionsWhenTheAlertsTableIsMissing() {
        CqlSession session = mock(CqlSession.class);
        when(session.execute(any(String.class)))
                .thenThrow(mock(InvalidQueryException.class));

        assertThatThrownBy(() ->
                CassandraSchemaInitializer.requireSchema(session, "alerts_db", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(
                        "Required Cassandra schema for alerts_db.alerts is missing or incompatible")
                .hasMessageContaining("CASSANDRA_SCHEMA_AUTO_CREATE=true");
    }
}
