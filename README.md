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
