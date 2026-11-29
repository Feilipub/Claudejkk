"""Opportunity scoring — pure functions.

Each factor is normalised to a 0-100 sub-score (higher = better), then a
weighted mean gives the final 0-100 score. Weights come from settings
(`scoring.weights`). Hard gates are evaluated separately: a high score never
overrides a failed gate.

Sub-score formulas (clamp(x) bounds x to [0, 1]):
  margin       = 100 * (0.5*clamp(margin_pct/target_margin) + 0.5*clamp(roi/target_roi))
  demand       = 100 * (0.6*clamp(sold/demand_target) + 0.4*sell_through)
  velocity     = 100 * clamp(1 - est_days/max_days)
  competition  = 100 * (1 - clamp(active/competition_ceiling))
  return_risk  = 100 * (1 - return_risk)
  availability = 100 if available and fresh, decays with staleness, 0 if unavailable
  shipping     = 100 * (1 - clamp(total_shipping / resale_price / 0.30))
  supplier     = 100 * supplier_reliability
  capital      = 100 * (1 - clamp(unit_cost / max_item_capital))
"""
from __future__ import annotations

from dataclasses import dataclass


def clamp(x: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, x))


@dataclass(frozen=True)
class ScoringInputs:
    margin_pct: float
    roi: float
    sold_count: int
    active_count: int
    category_base_days: float
    category_return_risk: float
    condition_known: bool
    available: bool
    hours_since_check: float | None
    stale_after_hours: float
    total_shipping: float
    resale_price: float
    supplier_reliability: float
    unit_cost: float
    max_item_capital: float
    price_position: float = 0.5  # 0 = cheapest of market, 1 = most expensive


@dataclass(frozen=True)
class ScoringParams:
    weights: dict
    target_margin_pct: float = 0.45
    target_roi: float = 1.0
    demand_target_sold: int = 10
    competition_ceiling: int = 60
    max_days_to_sell: float = 60


def sell_through(sold: int, active: int) -> float:
    total = sold + active
    return sold / total if total else 0.0


def estimate_days_to_sell(base_days: float, st: float, price_position: float, has_data: bool) -> float:
    """Heuristic: higher sell-through and lower price position => faster sale."""
    if not has_data:
        return base_days * 1.5  # penalise unknown demand
    demand_factor = 1.6 - 1.2 * st          # 1.6 (no sales) .. 0.4 (all sold)
    price_factor = 0.75 + 0.5 * price_position  # 0.75 (cheapest) .. 1.25 (priciest)
    return round(base_days * demand_factor * price_factor, 1)


def return_risk(category_risk: float, condition_known: bool) -> float:
    return clamp(category_risk + (0.0 if condition_known else 0.10))


def subscores(i: ScoringInputs, p: ScoringParams) -> dict[str, float]:
    st = sell_through(i.sold_count, i.active_count)
    has_data = (i.sold_count + i.active_count) > 0
    days = estimate_days_to_sell(i.category_base_days, st, i.price_position, has_data)

    if not i.available:
        avail = 0.0
    elif i.hours_since_check is None:
        avail = 50.0
    else:
        avail = 100.0 * clamp(1 - max(0.0, i.hours_since_check - i.stale_after_hours) / (i.stale_after_hours * 3))
        avail = max(avail, 30.0)

    ship_ratio = i.total_shipping / i.resale_price if i.resale_price > 0 else 1.0
    s = {
        "margin": 100 * (0.5 * clamp(i.margin_pct / p.target_margin_pct) + 0.5 * clamp(i.roi / p.target_roi)),
        "demand": 100 * (0.6 * clamp(i.sold_count / p.demand_target_sold) + 0.4 * st) if has_data else 25.0,
        "velocity": 100 * clamp(1 - days / p.max_days_to_sell),
        "competition": 100 * (1 - clamp(i.active_count / p.competition_ceiling)),
        "return_risk": 100 * (1 - return_risk(i.category_return_risk, i.condition_known)),
        "availability": avail,
        "shipping": 100 * (1 - clamp(ship_ratio / 0.30)),
        "supplier": 100 * clamp(i.supplier_reliability),
        "capital": 100 * (1 - clamp(i.unit_cost / i.max_item_capital)) if i.max_item_capital > 0 else 0.0,
    }
    return {k: round(v, 1) for k, v in s.items()} | {"_est_days_to_sell": days, "_sell_through": round(st, 3)}


def total_score(sub: dict[str, float], weights: dict) -> float:
    num = sum(weights.get(k, 0) * v for k, v in sub.items() if not k.startswith("_"))
    den = sum(w for k, w in weights.items() if k in sub)
    return round(num / den, 1) if den else 0.0


def supplier_reliability(
    rating: float | None, rating_count: int | None, orders_ok: int, orders_failed: int
) -> float:
    """Bayesian-ish reliability in [0,1].

    Platform rating (0-5) is shrunk toward a 0.5 prior by review count;
    our own order history then adjusts it (each failure weighs 3x a success).
    """
    prior, k = 0.5, 20
    if rating is not None:
        n = rating_count or 0
        r = (rating / 5.0 * n + prior * k) / (n + k)
    else:
        r = prior
    own = orders_ok + orders_failed
    if own:
        own_rate = orders_ok / (orders_ok + 3 * orders_failed)
        w = min(own / 10, 0.7)
        r = (1 - w) * r + w * own_rate
    return round(clamp(r), 3)
