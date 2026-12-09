#!/usr/bin/env python3
"""Collect local host metrics and expose threshold alerts over HTTP."""

from __future__ import annotations

import asyncio
import contextlib
import logging
import os
import time
from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from datetime import UTC, datetime

import psutil
import uvicorn
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, ConfigDict, Field

logger = logging.getLogger(__name__)


class Metrics(BaseModel):
    timestamp: datetime
    cpu_percent: float
    memory_percent: float
    memory_used_bytes: int
    memory_total_bytes: int
    swap_percent: float
    swap_used_bytes: int
    swap_total_bytes: int
    disk_path: str
    disk_percent: float
    disk_used_bytes: int
    disk_total_bytes: int
    load_average: tuple[float, float, float] | None
    process_count: int
    uptime_seconds: float


class Thresholds(BaseModel):
    model_config = ConfigDict(extra="forbid")

    cpu_percent: float = Field(default=85, gt=0, le=100)
    memory_percent: float = Field(default=90, gt=0, le=100)
    disk_percent: float = Field(default=90, gt=0, le=100)
    swap_percent: float = Field(default=75, gt=0, le=100)


class ThresholdPatch(Thresholds):
    """A partial threshold update. Omitted fields keep their current values."""


class Alert(BaseModel):
    metric: str
    value: float
    threshold: float
    severity: str = "warning"
    message: str


def collect_metrics() -> Metrics:
    """Take one sample of the system running this process."""
    memory = psutil.virtual_memory()
    swap = psutil.swap_memory()
    disk_path = os.path.abspath(os.sep)
    disk = psutil.disk_usage(disk_path)

    try:
        load_average: tuple[float, float, float] | None = psutil.getloadavg()
    except (AttributeError, OSError):
        load_average = None

    return Metrics(
        timestamp=datetime.now(UTC),
        cpu_percent=psutil.cpu_percent(interval=0.1),
        memory_percent=memory.percent,
        memory_used_bytes=memory.used,
        memory_total_bytes=memory.total,
        swap_percent=swap.percent,
        swap_used_bytes=swap.used,
        swap_total_bytes=swap.total,
        disk_path=disk_path,
        disk_percent=disk.percent,
        disk_used_bytes=disk.used,
        disk_total_bytes=disk.total,
        load_average=load_average,
        process_count=len(psutil.pids()),
        uptime_seconds=max(0.0, time.time() - psutil.boot_time()),
    )


class Monitor:
    def __init__(self, sampler: Callable[[], Metrics]) -> None:
        self.sampler = sampler
        self.metrics: Metrics | None = None
        self.thresholds = Thresholds()

    async def sample(self) -> None:
        try:
            self.metrics = await asyncio.to_thread(self.sampler)
        except Exception:
            self.metrics = None
            logger.exception("Could not collect host metrics")

    async def run(self, interval_seconds: float) -> None:
        while True:
            await asyncio.sleep(interval_seconds)
            await self.sample()


def active_alerts(metrics: Metrics, thresholds: Thresholds) -> list[Alert]:
    checks = (
        ("cpu_percent", metrics.cpu_percent, thresholds.cpu_percent, "CPU"),
        ("memory_percent", metrics.memory_percent, thresholds.memory_percent, "Memory"),
        ("disk_percent", metrics.disk_percent, thresholds.disk_percent, "Disk"),
        ("swap_percent", metrics.swap_percent, thresholds.swap_percent, "Swap"),
    )
    return [
        Alert(
            metric=metric,
            value=value,
            threshold=threshold,
            message=(
                f"{label} utilization is {value:.1f}%, "
                f"at or above the {threshold:.1f}% threshold"
            ),
        )
        for metric, value, threshold, label in checks
        if value >= threshold
    ]


def create_app(
    interval_seconds: float = 5.0,
    sampler: Callable[[], Metrics] = collect_metrics,
) -> FastAPI:
    if interval_seconds <= 0:
        raise ValueError("interval_seconds must be positive")

    monitor = Monitor(sampler)

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        await monitor.sample()
        task = asyncio.create_task(monitor.run(interval_seconds))
        try:
            yield
        finally:
            task.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await task

    application = FastAPI(
        title="Host monitor",
        version="0.1.0",
        lifespan=lifespan,
    )

    @application.get("/api/v1/metrics", response_model=Metrics)
    def read_metrics() -> Metrics:
        if monitor.metrics is None:
            raise HTTPException(status_code=503, detail="Metrics are not available yet")
        return monitor.metrics

    @application.get("/api/v1/alerts", response_model=list[Alert])
    def read_alerts() -> list[Alert]:
        if monitor.metrics is None:
            raise HTTPException(status_code=503, detail="Metrics are not available yet")
        return active_alerts(monitor.metrics, monitor.thresholds)

    @application.get("/api/v1/config", response_model=Thresholds)
    def read_config() -> Thresholds:
        return monitor.thresholds

    @application.patch("/api/v1/config", response_model=Thresholds)
    def update_config(patch: ThresholdPatch) -> Thresholds:
        updates = patch.model_dump(exclude_unset=True)
        monitor.thresholds = monitor.thresholds.model_copy(update=updates)
        return monitor.thresholds

    return application


app = create_app(
    interval_seconds=float(os.environ.get("MONITOR_INTERVAL", "5")),
)


if __name__ == "__main__":
    uvicorn.run(
        app,
        host=os.environ.get("HOST", "127.0.0.1"),
        port=int(os.environ.get("PORT", "8080")),
    )
