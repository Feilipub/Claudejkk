"""Runtime business settings backed by the `settings` table, falling back to defaults.json."""
from typing import Any

from sqlalchemy.orm import Session

from ..models import Setting
from . import catalog


def seed(db: Session) -> None:
    existing = {s.key for s in db.query(Setting.key).all()}
    for k, v in catalog.defaults().items():
        if k not in existing:
            db.add(Setting(key=k, value=v))
    db.commit()


def get(db: Session, key: str, default: Any = None) -> Any:
    row = db.get(Setting, key)
    if row is not None:
        return row.value
    return catalog.defaults().get(key, default)


def all_settings(db: Session) -> dict:
    out = dict(catalog.defaults())
    for row in db.query(Setting).all():
        out[row.key] = row.value
    return out


def set_many(db: Session, values: dict) -> dict:
    known = catalog.defaults()
    for k, v in values.items():
        if k not in known:
            raise KeyError(f"unknown setting '{k}'")
        expected = type(known[k])
        if expected is float and isinstance(v, int) and not isinstance(v, bool):
            v = float(v)
        if expected is not type(v) and not (expected is float and isinstance(v, float)):
            raise ValueError(f"setting '{k}' expects {expected.__name__}")
        row = db.get(Setting, k)
        if row:
            row.value = v
        else:
            db.add(Setting(key=k, value=v))
    db.commit()
    return all_settings(db)
