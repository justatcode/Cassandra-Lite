CREATE KEYSPACE IF NOT EXISTS ${keyspace}
WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1};

CREATE TABLE IF NOT EXISTS ${keyspace}.alerts (
    id uuid PRIMARY KEY,
    metric text,
    value double,
    threshold double,
    severity text,
    message text
);

CREATE TABLE IF NOT EXISTS ${keyspace}.alert_events (
    event_date date,
    event_id timeuuid,
    node_id text,
    event_timestamp timestamp,
    event_type text,
    metric text,
    value double,
    threshold double,
    severity text,
    message text,
    PRIMARY KEY ((event_date), event_id)
) WITH CLUSTERING ORDER BY (event_id DESC);

ALTER TABLE ${keyspace}.alert_events ADD IF NOT EXISTS node_id text;
