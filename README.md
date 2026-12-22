# Host monitor

A small Java service that samples local system metrics and exposes active
threshold alerts over a REST API. It tracks CPU, memory, swap, root filesystem
usage, load average, process count, and uptime.

Each instance can expose node-labeled metrics for Prometheus. The Docker Compose
demo runs two instances with shared Cassandra storage, Prometheus, and a
provisioned Grafana dashboard.

## Run

Install JDK 17 or newer and Maven 3.9 or newer.

Start Cassandra and wait for it to accept connections on `127.0.0.1:9042`.
On the first run, let the app create its keyspace and alert tables:

```sh
CASSANDRA_SCHEMA_AUTO_CREATE=true mvn spring-boot:run
```

The app applies the bundled schema at `src/main/resources/db/cassandra/schema.cql`.
This option creates a single-node keyspace with replication factor 1, so use it
only for local development. On later runs, use:

```sh
mvn spring-boot:run
```

The API listens on `127.0.0.1:8080` by default and samples every five seconds.
Set `HOST`, `PORT`, or `MONITOR_INTERVAL` to change those values. The interval
is in seconds. Keep the service on loopback unless you add authentication and
transport security. Cassandra connection settings can be changed with
`CASSANDRA_CONTACT_POINTS`, `CASSANDRA_PORT`, `CASSANDRA_LOCAL_DATACENTER`, and
`CASSANDRA_KEYSPACE`. If Cassandra requires authentication, also set
`SPRING_CASSANDRA_USERNAME` and `SPRING_CASSANDRA_PASSWORD`.

If automatic schema creation is disabled, startup checks that the configured
keyspace and `alert_events` table exist. It stops with setup instructions if
Cassandra is unreachable or the schema is missing. In production, provision the
schema through your deployment process and grant the app account only the
permissions it needs to read and write alert rows.

## Multi-node Docker setup

Docker Compose starts a local demo with two monitor containers, Cassandra,
Prometheus, and Grafana:

```sh
docker compose up --build -d
```

Open the dashboard at `http://127.0.0.1:3000` and sign in as `admin` with
password `admin`. Set `GRAFANA_ADMIN_PASSWORD` in `.env` before the first start
to choose another password. The monitor REST APIs are available at
`http://127.0.0.1:8081` and `http://127.0.0.1:8082`. Prometheus is at
`http://127.0.0.1:9090`.

The local containers are not separate computers, so their readings are not
independent machine metrics. On macOS with Docker Desktop, the containers run
inside Docker's Linux VM and do not report macOS metrics. The remote Linux agent
uses the host PID namespace and a read-only host-root mount to collect host
process and disk information.

The demo binds its web consoles and Cassandra port to loopback. Prometheus keeps
15 days of metric samples in a named volume. Cassandra and Grafana data also
persist in named volumes. `docker compose down` stops the services but keeps
their data; `docker compose down -v` deletes it.

### Add real machines

Run the central Prometheus and Grafana services on one private server. Provide a
Cassandra cluster that all monitor agents can reach over a private network or
VPN and secure with Cassandra authentication. This repository does not configure
Cassandra TLS, so do not send database traffic over an untrusted network. The
local demo's Cassandra is intentionally bound to loopback and has no
authentication; do not use it as a remote database.

On the central server, edit `deploy/prometheus/targets.yml` and list each
agent's reachable private address on port `9400`. Set each target group's
`node_id` label to the same value as that agent's `MONITOR_NODE_ID`.
Prometheus reloads the file within 30 seconds. Start the central services
without the demo agents:

```sh
docker compose up -d prometheus grafana
```

For real machines, run only Prometheus and Grafana from this Compose file and
configure a separate secured Cassandra service for the agents. Do not start the
local demo Cassandra as the remote database. Create the `host_monitor` keyspace
with replication suitable for that cluster, create the alert tables from
`src/main/resources/db/cassandra/schema.cql`, and apply the `node_id` column
migration before starting agents. Grant the agent account access only to the
required keyspace and tables.

On each monitored Linux machine, make a separate `.env.agent` from
`deploy/agent.env.example`. Set a unique `MONITOR_NODE_ID`, the central
Cassandra address and datacenter, and the Cassandra service credentials. Then
start the agent:

```sh
docker compose --env-file .env.agent -f compose.agent.yaml up --build -d
```

The agent keeps its REST API bound to that machine's loopback interface. The
metrics endpoint also defaults to loopback; set `MONITOR_METRICS_BIND_IP` in
`.env.agent` to the host's private interface address so central Prometheus can
scrape port `9400`. Restrict inbound access to that port in the host firewall
to the Prometheus server. The container runs as an unprivileged user, drops
Linux capabilities, and mounts the host filesystem read-only. It needs the host
PID namespace to count host processes. Keep the central database and metrics
endpoint off the public Internet.

Prometheus scrapes each agent's separate `/metrics` endpoint every five seconds.
Grafana shows CPU, memory, swap, disk, load average, process count, node
availability, and active-alert state by node. Prometheus keeps the sampled
alert-state graph for 15 days. Cassandra retains the discrete alert transition
history, with a `node_id` on each new event. Kafka is not part of this setup:
Prometheus pulls small metric snapshots directly, so a message broker would add
another service without solving a current need.

Run the tests with:

```sh
mvn test
```

## API

Read the latest sample:

```sh
curl http://127.0.0.1:8080/api/v1/metrics
```

Prometheus metrics are available separately at
`http://127.0.0.1:9400/metrics`. The endpoint labels samples with
`MONITOR_NODE_ID` and binds to loopback by default. Set `METRICS_HOST` to
`0.0.0.0` only when a Prometheus server on another machine must scrape it.

Read active alerts:

```sh
curl http://127.0.0.1:8080/api/v1/alerts
```

Read stored alert history for the current UTC day:

```sh
curl 'http://127.0.0.1:8080/api/v1/alerts/history?limit=50'
```

The sampling cycle records an event when a metric first reaches its threshold
and another when it falls below the current threshold. An active alert creates
no extra history rows on later samples. `GET /api/v1/alerts` only reports current
alerts and does not write to Cassandra.

History is partitioned by UTC date and sorted newest first. Set `date` to a
`YYYY-MM-DD` value to read another day. Pages default to 50 events and accept
up to 100. When `has_more` is true, pass `next_cursor` as the `cursor` query
parameter along with the same date:

```sh
curl 'http://127.0.0.1:8080/api/v1/alerts/history?date=2026-01-01&limit=50&cursor=TIME_UUID'
```

The app applies a 90-day Cassandra TTL to new events by default. Set
`ALERT_HISTORY_RETENTION_DAYS` to a value from 1 to 3650 to change it. Queue
capacity defaults to 10,000 events, flush batches to 100, and the flush interval
to one second. Set `ALERT_HISTORY_QUEUE_CAPACITY`,
`ALERT_HISTORY_BATCH_SIZE`, or `ALERT_HISTORY_FLUSH_INTERVAL_MS` to change
those limits.

The app retries failed writes with exponential backoff and retains the pending
batch in memory. Check `GET /api/v1/alerts/history/status` for pending events,
dropped events, and the latest persistence failure. If the queue fills, the
status changes to `degraded` and counts dropped events. Pending events do not
survive an app restart. The previous `alerts` table is retained as legacy data;
the history endpoint reads new transition events from `alert_events` and does
not migrate old snapshots. Metrics and threshold changes remain in memory and
reset when the app restarts.

### Optional AI advice

The AI advisor is off by default. When enabled, the app sends one request to an
OpenAI-compatible chat-completions endpoint for each new `TRIGGERED` alert. It
sends only the alert metric, value, threshold, severity, and timestamp. It does
not send process details or credentials. The response is advisory text only.
The model cannot call the monitor API or stop processes.

Copy `.env.example` to `.env`, then add your provider key:

```sh
cp .env.example .env
# Set AI_ADVISOR_API_KEY_OR or AI_ADVISOR_API_KEY_G in .env.
mvn spring-boot:run
```

Spring loads `.env` automatically. Git ignores it so the API key stays local.
`AI_ADVISOR_PROVIDER=auto` selects OpenRouter when its key is present, otherwise
Gemini when its key is present. If both keys are present, auto selects
OpenRouter. Set the provider to `openrouter` or `gemini` to choose explicitly.
The selected provider determines which key the app sends.
The example file uses OpenRouter's chat-completions URL and
`meta/muse-ember-1.1:free`, which returned advice in a live app test. OpenRouter
lists this free model as retiring on December 16, 2026. Set `AI_ADVISOR_MODEL`
to another model ID when you choose a replacement. For
Gemini, set `AI_ADVISOR_PROVIDER=gemini` and set `AI_ADVISOR_MODEL` to a model
enabled for your AI Studio key. OpenRouter's
[free model list](https://openrouter.ai/collections/free-models) shows current
options. `AI_ADVISOR_API_URL` can override the provider's default endpoint. If
you set it, make sure it matches the selected provider. The app requires HTTPS,
except for HTTP endpoints on loopback for local testing. Do not send the
process-control token to the AI provider. When enabled without the selected
provider key, the app fails at startup. When disabled, it makes no AI requests.

Read the latest advice and advisor status:

```sh
curl http://127.0.0.1:8080/api/v1/alerts/advice
```

Advice requests run on a separate worker with a bounded queue. The endpoint
reports whether the advisor is disabled, idle, pending, ready, or in error,
and counts dropped requests. The app stores only the latest result in memory.
Treat model output as untrusted and verify it before acting. This first version
does not execute recommendations. Process actions still require a separate,
explicit request through the existing protected endpoint.

Read process details. Results are sorted by process ID; `offset` and `limit`
allow paging (`limit` defaults to 50 and is capped at 100):

```sh
curl 'http://127.0.0.1:8080/api/v1/processes?offset=0&limit=50'
```

The response includes process IDs, parent IDs, names, state, thread count,
resident and virtual memory, uptime, start time as `start_time_epoch_millis`,
bitness, and a `has_more` flag. It intentionally excludes command lines,
executable paths, environment variables, and usernames. Keep this endpoint on
loopback because process metadata can still reveal information about the host.

Request normal termination of a process:

```sh
export PROCESS_CONTROL_TOKEN="$(openssl rand -hex 32)"
mvn spring-boot:run
```

Copy `start_time_epoch_millis` for the selected process from
`GET /api/v1/processes`. Include that value with the PID so the app can reject
stale PIDs. Replace the example PID and timestamp below with values from the
same process row:

```sh
export PROCESS_START_TIME_EPOCH_MILLIS=1760000000000
curl -X POST "http://127.0.0.1:8080/api/v1/processes/1234/stop?start_time_epoch_millis=$PROCESS_START_TIME_EPOCH_MILLIS" \
  -H "Authorization: Bearer $PROCESS_CONTROL_TOKEN"
```

Process control stays disabled unless `PROCESS_CONTROL_TOKEN` contains at least
32 characters. The endpoint refuses to stop PID 1 or the monitor itself and
checks that the process start time still matches before requesting normal
termination. If it does not match, refresh the process list and retry. The
check narrows PID-reuse risk, though the operating system does not provide an
atomic compare-and-terminate operation. The endpoint never forces termination,
and a successful response means the request was sent, not that the process has
exited. The operating system may deny access.

Read the thresholds:

```sh
curl http://127.0.0.1:8080/api/v1/config
```

Change one or more thresholds. Values must be greater than 0 and at most 100:

```sh
curl -X PATCH http://127.0.0.1:8080/api/v1/config \
  -H 'Content-Type: application/json' \
  -d '{"cpu_percent":80,"disk_percent":85}'
```

The defaults are 85% CPU, 90% memory, 90% disk, and 75% swap. Alerts are
reported when a metric reaches or exceeds its threshold.

## Local dashboard and optional email

Open http://127.0.0.1:8080/ on the monitored machine. The dashboard refreshes
every five seconds. CPU history is local to the browser tab. The five latest
events for today (UTC) come from Cassandra and can include other nodes.
Latest AI advice may refer to an earlier incident. It never executes actions.

Email is off by default. For authenticated STARTTLS, set these environment
variables on the running monitor using your approved secret manager or local
shell. Never commit passwords. For Docker, pass them to the agent container.

| Variable | Purpose |
| --- | --- |
| SPRING_PROFILES_ACTIVE | Include the alertmail profile |
| SMTP_HOST, SMTP_PORT | SMTP server and port (default 587) |
| SMTP_USERNAME, SMTP_PASSWORD | Credentials for the sending account |
| ALERT_FROM | Authorized sender address |
| ALERT_TO | One recipient address |

Restart the application. Each new TRIGGERED or RESOLVED event queues one
plain-text email independently of the dashboard and AI advisor. Delivery is
best effort. Failed sends and queue overflows are logged without retries.
Pending mail can be lost on shutdown.

Run `mvn test` for backend tests. To check delivery, use an approved test
inbox on a development machine. Record the memory threshold, lower it below
the current reading for two samples, then restore it. Check for one trigger
and one recovery if usage is below the restored threshold.
