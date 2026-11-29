"""Activity log + alerts (with de-duplication and optional external notification)."""
import logging

from sqlalchemy.orm import Session

from ..models import Alert, LogEntry, utcnow
from . import notify

logger = logging.getLogger("autopilot")


def log(db: Session, source: str, message: str, level: str = "info", **context) -> None:
    getattr(logger, level if level in ("debug", "info", "warning", "error") else "info")(f"[{source}] {message}")
    db.add(LogEntry(level=level, source=source, message=message, context=context))


def raise_alert(
    db: Session,
    *,
    severity: str,
    kind: str,
    message: str,
    source: str,
    entity_type: str | None = None,
    entity_id: int | None = None,
    dedup: bool = True,
) -> Alert | None:
    """Create an alert unless an identical open one exists. Returns the new alert or None."""
    key = f"{kind}:{entity_type}:{entity_id}"
    if dedup:
        existing = (
            db.query(Alert)
            .filter(Alert.dedup_key == key, Alert.status != "resolved")
            .first()
        )
        if existing:
            return None
    a = Alert(severity=severity, kind=kind, message=message, source=source,
              entity_type=entity_type, entity_id=entity_id, dedup_key=key)
    db.add(a)
    log(db, source, f"ALERT[{severity}] {message}", level="warning" if severity != "info" else "info")
    if severity == "critical":
        notify.send(f"[Autopilot] {message}")
    return a


def resolve_alerts(db: Session, kind: str, entity_type: str | None, entity_id: int | None) -> int:
    key = f"{kind}:{entity_type}:{entity_id}"
    rows = db.query(Alert).filter(Alert.dedup_key == key, Alert.status != "resolved").all()
    for r in rows:
        r.status = "resolved"
        r.resolved_at = utcnow()
    return len(rows)
