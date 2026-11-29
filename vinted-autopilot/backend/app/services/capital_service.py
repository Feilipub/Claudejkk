"""Capital state computed from the database."""
from sqlalchemy import func
from sqlalchemy.orm import Session

from ..core import capital
from ..models import LedgerEntry, Product, PurchaseRequest
from . import settings_store

HELD_STATUSES = ("purchased", "listed", "ordered")
OPEN_PR_STATUSES = ("pending_approval", "approved")


def rules(db: Session) -> capital.CapitalRules:
    return capital.CapitalRules(
        max_item_fraction=float(settings_store.get(db, "capital.max_item_fraction")),
        reserve_fraction=float(settings_store.get(db, "capital.reserve_fraction")),
        max_open_positions=int(settings_store.get(db, "capital.max_open_positions")),
    )


def state(db: Session) -> capital.CapitalState:
    cash = db.query(func.coalesce(func.sum(LedgerEntry.amount), 0.0)).scalar() or 0.0
    open_prs = db.query(PurchaseRequest).filter(PurchaseRequest.status.in_(OPEN_PR_STATUSES)).all()
    committed = sum(p.amount for p in open_prs)
    held = db.query(Product).filter(Product.status.in_(HELD_STATUSES)).all()
    # Paid items count as inventory whether in hand or still in transit to us.
    inventory = sum((p.actual_cost or 0.0) for p in held)
    held_ids = {p.id for p in held}
    positions = len(held) + len({pr.product_id for pr in open_prs if pr.product_id not in held_ids})
    return capital.CapitalState(cash=float(cash), committed=committed, inventory_at_cost=inventory,
                                open_positions=positions)


def summary(db: Session) -> dict:
    return capital.summary(state(db), rules(db))


def check(db: Session, amount: float, already_committed: bool = False) -> capital.CapitalCheck:
    return capital.check_purchase(amount, state(db), rules(db), already_committed=already_committed)
