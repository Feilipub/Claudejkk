"""Capital management — pure functions.

    equity            = cash + inventory_at_cost
    reserve           = equity * reserve_fraction           (never spent)
    available         = cash - committed - reserve
    max_item_capital  = equity * max_item_fraction

A purchase is allowed only if every rule passes. The system only *checks*;
spending always requires explicit human approval and manual payment.
"""
from __future__ import annotations

from dataclasses import asdict, dataclass


@dataclass(frozen=True)
class CapitalState:
    cash: float              # ledger balance
    committed: float         # approved / pending purchase requests not yet executed
    inventory_at_cost: float  # bought, not yet sold
    open_positions: int      # products purchased or committed, not yet sold


@dataclass(frozen=True)
class CapitalRules:
    max_item_fraction: float = 0.25
    reserve_fraction: float = 0.15
    max_open_positions: int = 4


def summary(s: CapitalState, r: CapitalRules) -> dict:
    equity = s.cash + s.inventory_at_cost
    reserve = max(0.0, equity * r.reserve_fraction)
    available = s.cash - s.committed - reserve
    return {
        "cash": round(s.cash, 2),
        "committed": round(s.committed, 2),
        "inventory_at_cost": round(s.inventory_at_cost, 2),
        "equity": round(equity, 2),
        "reserve": round(reserve, 2),
        "available": round(max(0.0, available), 2),
        "max_item_capital": round(max(0.0, equity * r.max_item_fraction), 2),
        "open_positions": s.open_positions,
        "max_open_positions": r.max_open_positions,
    }


@dataclass
class CapitalCheck:
    allowed: bool
    amount: float
    reasons: list[str]
    snapshot: dict

    def to_dict(self) -> dict:
        return asdict(self)


def check_purchase(amount: float, s: CapitalState, r: CapitalRules, *, already_committed: bool = False) -> CapitalCheck:
    """Can we commit `amount` to one item? `already_committed` = amount already counted in s.committed."""
    snap = summary(s, r)
    reasons: list[str] = []
    available = snap["available"] + (amount if already_committed else 0.0)
    if amount <= 0:
        reasons.append("amount must be positive")
    if amount > snap["max_item_capital"] + 1e-9:
        reasons.append(
            f"EUR {amount:.2f} exceeds per-item cap EUR {snap['max_item_capital']:.2f} "
            f"({r.max_item_fraction:.0%} of equity)"
        )
    if amount > available + 1e-9:
        reasons.append(f"EUR {amount:.2f} exceeds available capital EUR {available:.2f} (after reserve)")
    positions = s.open_positions - (1 if already_committed else 0)
    if positions >= r.max_open_positions:
        reasons.append(f"open positions {positions} >= max {r.max_open_positions}")
    return CapitalCheck(allowed=not reasons, amount=round(amount, 2), reasons=reasons, snapshot=snap)


def reinvestment_plan(realised_profit: float, reinvest_ratio: float) -> dict:
    """Split realised profit between reinvestment and withdrawable earnings."""
    p = max(0.0, realised_profit)
    return {
        "realised_profit": round(realised_profit, 2),
        "reinvest": round(p * reinvest_ratio, 2),
        "withdrawable": round(p * (1 - reinvest_ratio), 2),
        "reinvest_ratio": reinvest_ratio,
    }
