# Host monitor

A small Python service that samples local system metrics and exposes active
threshold alerts over a REST API. It tracks CPU, memory, swap, root filesystem
usage, load average, process count, and uptime.

## Run

Python 3.11 or newer and [uv](https://docs.astral.sh/uv/) are required.

```sh
uv sync
uv run python app.py
```

The API listens on `127.0.0.1:8080` by default and samples every five seconds.
Set `HOST`, `PORT`, or `MONITOR_INTERVAL` to change those values. Keep the
service on loopback unless you add authentication and transport security.

## API

Read the latest sample:

```sh
curl http://127.0.0.1:8080/api/v1/metrics
```

Read active alerts:

```sh
curl http://127.0.0.1:8080/api/v1/alerts
```

Read the default thresholds:

```sh
curl http://127.0.0.1:8080/api/v1/config
```

Change one or more thresholds. Values are percentages between 0 and 100:

```sh
curl -X PATCH http://127.0.0.1:8080/api/v1/config \
  -H 'Content-Type: application/json' \
  -d '{"cpu_percent":80,"disk_percent":85}'
```

The defaults are 85% CPU, 90% memory, 90% disk, and 75% swap. Alerts are
reported when a metric reaches or exceeds its threshold. Config changes stay
in memory and reset to defaults when the service restarts.

Run the tests with:

```sh
uv run pytest
```
