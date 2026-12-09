from __future__ import annotations

from datetime import UTC, datetime
from types import SimpleNamespace
from unittest.mock import patch

import psutil
import pytest
from fastapi.testclient import TestClient

from app import Metrics, collect_metrics, create_app


def sample_metrics() -> Metrics:
    return Metrics(
        timestamp=datetime(2026, 1, 1, tzinfo=UTC),
        cpu_percent=86,
        memory_percent=91,
        memory_used_bytes=910,
        memory_total_bytes=1000,
        swap_percent=70,
        swap_used_bytes=70,
        swap_total_bytes=100,
        disk_path="/",
        disk_percent=90,
        disk_used_bytes=900,
        disk_total_bytes=1000,
        load_average=(1.0, 0.8, 0.6),
        process_count=12,
        uptime_seconds=3600,
    )


def test_collect_metrics_reads_system_counters() -> None:
    with (
        patch.object(
            psutil,
            "virtual_memory",
            return_value=SimpleNamespace(percent=40.0, used=400, total=1000),
        ),
        patch.object(
            psutil,
            "swap_memory",
            return_value=SimpleNamespace(percent=10.0, used=100, total=1000),
        ),
        patch.object(
            psutil,
            "disk_usage",
            return_value=SimpleNamespace(percent=50.0, used=500, total=1000),
        ) as disk_usage,
        patch.object(psutil, "getloadavg", return_value=(1.0, 0.5, 0.25)),
        patch.object(psutil, "cpu_percent", return_value=20.0),
        patch.object(psutil, "pids", return_value=[1, 2, 3]),
        patch.object(psutil, "boot_time", return_value=1.0),
    ):
        metrics = collect_metrics()

    assert metrics.cpu_percent == 20
    assert metrics.memory_percent == 40
    assert metrics.disk_percent == 50
    assert metrics.swap_percent == 10
    assert metrics.load_average == (1.0, 0.5, 0.25)
    assert metrics.process_count == 3
    assert metrics.uptime_seconds > 0
    disk_usage.assert_called_once_with("/")


def test_metrics_endpoint_returns_latest_sample() -> None:
    with TestClient(create_app(sampler=sample_metrics)) as client:
        response = client.get("/api/v1/metrics")

    assert response.status_code == 200
    assert response.json()["cpu_percent"] == 86
    assert response.json()["disk_path"] == "/"


def test_metrics_endpoint_returns_unavailable_after_collection_failure() -> None:
    def failing_sampler() -> Metrics:
        raise OSError("system counters unavailable")

    with TestClient(create_app(sampler=failing_sampler)) as client:
        response = client.get("/api/v1/metrics")

    assert response.status_code == 503


def test_alerts_use_defaults_and_updated_thresholds() -> None:
    with TestClient(create_app(sampler=sample_metrics)) as client:
        defaults = client.get("/api/v1/config")
        alerts = client.get("/api/v1/alerts")
        updated = client.patch(
            "/api/v1/config",
            json={"cpu_percent": 95, "disk_percent": 95},
        )
        remaining_alerts = client.get("/api/v1/alerts")

    assert defaults.json() == {
        "cpu_percent": 85,
        "memory_percent": 90,
        "disk_percent": 90,
        "swap_percent": 75,
    }
    assert {alert["metric"] for alert in alerts.json()} == {
        "cpu_percent",
        "memory_percent",
        "disk_percent",
    }
    assert updated.json()["cpu_percent"] == 95
    assert updated.json()["memory_percent"] == 90
    assert [alert["metric"] for alert in remaining_alerts.json()] == ["memory_percent"]


@pytest.mark.parametrize(
    "payload",
    [
        {"cpu_percent": 0},
        {"disk_percent": 101},
        {"unknown_metric": 80},
        {"swap_percent": None},
    ],
)
def test_config_rejects_invalid_updates(payload: dict[str, object]) -> None:
    with TestClient(create_app(sampler=sample_metrics)) as client:
        response = client.patch("/api/v1/config", json=payload)

    assert response.status_code == 422
