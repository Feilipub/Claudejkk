"""In-process scheduler (APScheduler). One process = simplest viable deploy.

For horizontal scaling later, move `run_pipeline` / agent jobs to a worker
(e.g. a cron job or a queue) — agents are already stateless over the DB.
"""
from __future__ import annotations

import logging

from apscheduler.schedulers.background import BackgroundScheduler

from ..db import SessionLocal
from ..services import settings_store
from .agents import ALL, PIPELINE_ORDER
from .base import execute

logger = logging.getLogger("autopilot.scheduler")
_scheduler: BackgroundScheduler | None = None

JOBS = {
    "scout_pipeline": ("schedule.scout_minutes", ["market_scout", "demand_analyst", "price_analyst", "listing_builder"]),
    "monitor": ("schedule.monitor_minutes", ["inventory_monitor"]),
    "orders": ("schedule.orders_minutes", ["order_manager"]),
    "risk": ("schedule.risk_minutes", ["risk_manager"]),
    "finance": ("schedule.finance_minutes", ["finance"]),
}


def run_agents(keys: list[str], trigger: str = "schedule") -> list:
    return [execute(ALL[k], trigger) for k in keys]


def run_pipeline(trigger: str = "manual") -> list:
    return run_agents(PIPELINE_ORDER, trigger)


def start() -> None:
    global _scheduler
    if _scheduler:
        return
    db = SessionLocal()
    try:
        intervals = {name: int(settings_store.get(db, key)) for name, (key, _) in JOBS.items()}
    finally:
        db.close()
    _scheduler = BackgroundScheduler(timezone="UTC")
    for name, (_, keys) in JOBS.items():
        _scheduler.add_job(run_agents, "interval", minutes=max(5, intervals[name]), args=[keys],
                           id=name, max_instances=1, coalesce=True)
    _scheduler.start()
    logger.info("scheduler started: %s", intervals)


def stop() -> None:
    global _scheduler
    if _scheduler:
        _scheduler.shutdown(wait=False)
        _scheduler = None


def jobs() -> list[dict]:
    if not _scheduler:
        return []
    return [{"id": j.id, "next_run": j.next_run_time.isoformat() if j.next_run_time else None,
             "agents": JOBS[j.id][1]} for j in _scheduler.get_jobs()]
