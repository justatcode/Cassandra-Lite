# Host monitor

A small Java service that samples local system metrics and exposes active
threshold alerts over a REST API. It tracks CPU, memory, swap, root filesystem
usage, load average, process count, and uptime.

## Run

Install JDK 21 or newer and Maven 3.9 or newer.

```sh
mvn spring-boot:run
```

The API listens on `127.0.0.1:8080` by default and samples every five seconds.
Set `HOST`, `PORT`, or `MONITOR_INTERVAL` to change those values. The interval
is in seconds. Keep the service on loopback unless you add authentication and
transport security.

Run the tests with:

```sh
mvn test
```

## API

Read the latest sample:

```sh
curl http://127.0.0.1:8080/api/v1/metrics
```

Read active alerts:

```sh
curl http://127.0.0.1:8080/api/v1/alerts
```

Read process details. Results are sorted by process ID; `offset` and `limit`
allow paging (`limit` defaults to 50 and is capped at 100):

```sh
curl 'http://127.0.0.1:8080/api/v1/processes?offset=0&limit=50'
```

The response includes process IDs, parent IDs, names, state, thread count,
resident and virtual memory, uptime, bitness, and a `has_more` flag. It
intentionally excludes command lines, executable paths, environment variables,
and usernames. Keep this endpoint on loopback because process metadata can
still reveal information about the host.

Request normal termination of a process:

```sh
export PROCESS_CONTROL_TOKEN="$(openssl rand -hex 32)"
mvn spring-boot:run
```

In another terminal, send the token with a `POST` request:

```sh
curl -X POST http://127.0.0.1:8080/api/v1/processes/1234/stop \
  -H "Authorization: Bearer $PROCESS_CONTROL_TOKEN"
```

Process control stays disabled unless `PROCESS_CONTROL_TOKEN` contains at least
32 characters. The endpoint refuses to stop PID 1 or the monitor itself and
only requests normal termination when the platform supports it. It never
forces termination, and a successful response means the request was sent, not
that the process has exited. The operating system may deny access.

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
reported when a metric reaches or exceeds its threshold. Metrics and config
changes stay in memory and reset when the service restarts. This service does
not store alert history or send notifications.
