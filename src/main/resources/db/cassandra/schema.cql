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
