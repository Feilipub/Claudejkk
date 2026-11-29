"""Agent base class and runner. Every run is recorded in `agent_runs`."""
from __future__ import annotations

import logging
import threading
import traceback

from sqlalchemy.orm import Session

from ..db import SessionLocal
from ..models import AgentRun, utcnow
from ..services import activity

logger = logging.getLogger("autopilot.agents")
_locks: dict[str, threading.Lock] = {}


class Agent:
    key: str = ""
    label: str = ""
    role: str = ""

    def run(self, db: Session) -> tuple[str, dict]:
        """Do the work. Return (human summary, stats). Must not commit."""
        raise NotImplementedError


def execute(agent: Agent, trigger: str = "schedule", db: Session | None = None) -> AgentRun:
    """Run an agent in its own transaction; never raises (errors are recorded)."""
    lock = _locks.setdefault(agent.key, threading.Lock())
    own = db is None
    db = db or SessionLocal()
    run = AgentRun(agent=agent.key, trigger=trigger)
    if not lock.acquire(blocking=False):
        run.status, run.summary, run.finished_at = "skipped", "already running", utcnow()
        db.add(run)
        db.commit()
        if own:
            db.close()
        return run
    try:
        db.add(run)
        db.commit()
        summary, stats = agent.run(db)
        run.status, run.summary, run.stats = "success", summary, stats
        run.finished_at = utcnow()
        db.commit()
    except Exception as e:  # record, alert, continue
        db.rollback()
        run = db.merge(run)
        run.status, run.error, run.finished_at = "error", f"{e}\n{traceback.format_exc()[-1500:]}", utcnow()
        run.summary = f"failed: {e}"
        activity.raise_alert(db, severity="warning", kind="agent_error", source=agent.key,
                             entity_type="agent", entity_id=None, message=f"Agent {agent.label} failed: {e}")
        db.commit()
        logger.exception("agent %s failed", agent.key)
    finally:
        lock.release()
        if own:
            db.close()
    return run
