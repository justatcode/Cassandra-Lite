package com.example.hostmonitor;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.CqlSessionBuilder;
import com.datastax.oss.driver.api.core.servererrors.InvalidQueryException;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;

public final class CassandraSchemaInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    private static final Logger LOGGER =
            Logger.getLogger(CassandraSchemaInitializer.class.getName());
    private static final String TABLE_NAME = "alert_events";
    private static final Pattern VALID_KEYSPACE = Pattern.compile("[a-z][a-z0-9_]*");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        Environment environment = applicationContext.getEnvironment();
        String keyspace = environment.getProperty("spring.cassandra.keyspace-name", "alerts_db");
        validateKeyspace(keyspace);

        boolean autoCreate =
                environment.getProperty("monitor.cassandra.schema-auto-create", Boolean.class, false);
        String contactPoints =
                environment.getProperty("spring.cassandra.contact-points", "127.0.0.1");
        int port = environment.getProperty("spring.cassandra.port", Integer.class, 9042);

        try (CqlSession session = openSession(environment)) {
            if (autoCreate) {
                createSchema(session, keyspace);
                LOGGER.info("Applied the bundled Cassandra alert schema");
            }
            requireSchema(session, keyspace, autoCreate);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException(
                    ("Could not validate or initialize Cassandra at %s on port %d. Check that "
                            + "Cassandra is reachable and that the configured datacenter, "
                            + "credentials, and schema permissions are valid. ")
                            .formatted(contactPoints, port)
                            + "Check spring.cassandra.contact-points and spring.cassandra.port.",
                    exception);
        }
    }

    static void requireSchema(CqlSession session, String keyspace, boolean autoCreate) {
        String columns = "event_date, event_id, node_id, event_timestamp, event_type, metric, "
                + "value, threshold, severity, message";
        String query = "SELECT %s FROM %s.%s LIMIT 1".formatted(columns, keyspace, TABLE_NAME);
        try {
            session.execute(query);
        } catch (InvalidQueryException exception) {
            throw missingSchema(keyspace, autoCreate, exception);
        }
    }

    private static IllegalStateException missingSchema(
            String keyspace, boolean autoCreate, InvalidQueryException cause) {
        String setupHint = autoCreate
                ? "The configured auto-create option did not create it."
                : "For local development, set CASSANDRA_SCHEMA_AUTO_CREATE=true when starting "
                        + "the app.";
        return new IllegalStateException(
                "Required Cassandra schema for %s.%s is missing or incompatible. %s Apply "
                        .formatted(keyspace, TABLE_NAME, setupHint)
                        + "src/main/resources/db/cassandra/schema.cql with a Cassandra admin "
                        + "account or configure the schema before starting the app.",
                cause);
    }

    private static void createSchema(CqlSession session, String keyspace) {
        try (var input = new ClassPathResource("db/cassandra/schema.cql").getInputStream()) {
            String schema = new String(
                    input.readAllBytes(), StandardCharsets.UTF_8);
            for (String statement : schemaStatements(schema, keyspace)) {
                session.execute(statement);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read the bundled Cassandra schema", exception);
        }
    }

    static List<String> schemaStatements(String schema, String keyspace) {
        validateKeyspace(keyspace);
        return Arrays.stream(schema.replace("${keyspace}", keyspace).split(";"))
                .map(String::strip)
                .filter(statement -> !statement.isEmpty())
                .toList();
    }

    private static void validateKeyspace(String keyspace) {
        if (keyspace == null || !VALID_KEYSPACE.matcher(keyspace).matches()) {
            throw new IllegalStateException(
                    "spring.cassandra.keyspace-name must be a simple Cassandra identifier");
        }
    }

    private static CqlSession openSession(Environment environment) {
        String[] contacts = environment
                .getProperty("spring.cassandra.contact-points", "127.0.0.1")
                .split(",");
        int port = environment.getProperty("spring.cassandra.port", Integer.class, 9042);
        String localDatacenter =
                environment.getProperty("spring.cassandra.local-datacenter", "datacenter1");

        List<InetSocketAddress> contactPoints = Arrays.stream(contacts)
                .map(String::strip)
                .filter(contact -> !contact.isEmpty())
                .map(contact -> new InetSocketAddress(contact, port))
                .toList();
        if (contactPoints.isEmpty()) {
            throw new IllegalStateException("At least one Cassandra contact point is required");
        }

        CqlSessionBuilder builder = CqlSession.builder()
                .addContactPoints(contactPoints)
                .withLocalDatacenter(localDatacenter);
        String username = environment.getProperty("spring.cassandra.username");
        String password = environment.getProperty("spring.cassandra.password");
        if (username != null || password != null) {
            if (username == null || password == null) {
                throw new IllegalStateException(
                        "Configure both spring.cassandra.username and spring.cassandra.password");
            }
            builder.withAuthCredentials(username, password);
        }
        return builder.build();
    }
}
