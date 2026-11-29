"""Pricing engine — pure functions, no I/O.

Formulas (all amounts EUR):

    unit_cost      = acquisition_price + inbound_shipping + packaging + ops_cost
    fees(P)        = P * (seller_fee_pct + payment_fee_pct) + seller_fee_fixed
    return_res(P)  = return_rate * (return_shipping_cost + P * return_loss_fraction)
    net_profit(P)  = P - fees(P) - outbound_shipping - unit_cost - return_res(P)
    margin_pct(P)  = net_profit(P) / P
    roi(P)         = net_profit(P) / unit_cost

Minimum acceptable price is the smallest P that satisfies all three gates
(min margin %, min absolute profit, min ROI), solved in closed form because
net_profit is linear in P:  net_profit(P) = a*P - b
    a = 1 - seller_fee_pct - payment_fee_pct - return_rate*return_loss_fraction
    b = unit_cost + seller_fee_fixed + outbound_shipping + return_rate*return_shipping_cost
"""
from __future__ import annotations

import math
from dataclasses import asdict, dataclass, field
from statistics import median


@dataclass(frozen=True)
class CostInputs:
    acquisition_price: float
    inbound_shipping: float = 0.0
    packaging_cost: float = 0.6
    ops_cost_per_unit: float = 0.5


@dataclass(frozen=True)
class ChannelFees:
    seller_fee_pct: float = 0.0
    seller_fee_fixed: float = 0.0
    payment_fee_pct: float = 0.0
    outbound_shipping_cost: float = 0.0  # paid by seller (0 if buyer pays)


@dataclass(frozen=True)
class PricingPolicy:
    min_margin_pct: float = 0.25
    min_profit_abs: float = 5.0
    min_roi: float = 0.30
    return_rate: float = 0.15
    return_shipping_cost: float = 6.0
    return_loss_fraction: float = 0.10
    aggressive_undercut: float = 0.97
    fallback_markup: dict = field(
        default_factory=lambda: {"aggressive": 1.6, "balanced": 1.9, "premium": 2.3}
    )


@dataclass
class PriceBreakdown:
    price: float
    fees: float
    outbound_shipping: float
    unit_cost: float
    return_reserve: float
    net_profit: float
    margin_pct: float
    roi: float
    viable: bool
    failures: list[str]


@dataclass
class PricingResult:
    unit_cost: float
    min_price: float | None  # None => no price can satisfy the gates
    market_reference: dict
    strategies: dict[str, PriceBreakdown]
    recommended_strategy: str | None
    recommended_price: float | None
    viable: bool
    confidence: str
    gate_failures: list[str]

    def to_dict(self) -> dict:
        d = asdict(self)
        return d


def unit_cost(c: CostInputs) -> float:
    return round(c.acquisition_price + c.inbound_shipping + c.packaging_cost + c.ops_cost_per_unit, 2)


def _linear_coeffs(cost: float, fees: ChannelFees, pol: PricingPolicy) -> tuple[float, float]:
    a = 1 - fees.seller_fee_pct - fees.payment_fee_pct - pol.return_rate * pol.return_loss_fraction
    b = cost + fees.seller_fee_fixed + fees.outbound_shipping_cost + pol.return_rate * pol.return_shipping_cost
    return a, b


def breakdown(price: float, cost: float, fees: ChannelFees, pol: PricingPolicy) -> PriceBreakdown:
    fee_amt = price * (fees.seller_fee_pct + fees.payment_fee_pct) + fees.seller_fee_fixed
    ret = pol.return_rate * (pol.return_shipping_cost + price * pol.return_loss_fraction)
    profit = price - fee_amt - fees.outbound_shipping_cost - cost - ret
    margin = profit / price if price > 0 else -1.0
    roi = profit / cost if cost > 0 else 0.0
    failures = []
    if margin < pol.min_margin_pct - 1e-9:
        failures.append(f"margin {margin:.0%} < min {pol.min_margin_pct:.0%}")
    if profit < pol.min_profit_abs - 1e-9:
        failures.append(f"profit EUR {profit:.2f} < min EUR {pol.min_profit_abs:.2f}")
    if roi < pol.min_roi - 1e-9:
        failures.append(f"ROI {roi:.0%} < min {pol.min_roi:.0%}")
    return PriceBreakdown(
        price=round(price, 2), fees=round(fee_amt, 2), outbound_shipping=round(fees.outbound_shipping_cost, 2),
        unit_cost=round(cost, 2), return_reserve=round(ret, 2), net_profit=round(profit, 2),
        margin_pct=round(margin, 4), roi=round(roi, 4), viable=not failures, failures=failures,
    )


def min_acceptable_price(cost: float, fees: ChannelFees, pol: PricingPolicy) -> float | None:
    """Smallest price meeting min margin %, min profit and min ROI. None if impossible."""
    a, b = _linear_coeffs(cost, fees, pol)
    candidates = []
    # margin: a*P - b >= m*P  ->  P >= b / (a - m)
    if a - pol.min_margin_pct <= 0:
        return None
    candidates.append(b / (a - pol.min_margin_pct))
    if a <= 0:
        return None
    # abs profit: a*P - b >= k
    candidates.append((b + pol.min_profit_abs) / a)
    # roi: a*P - b >= r*cost
    candidates.append((b + pol.min_roi * cost) / a)
    # round UP to the cent so the gate still holds after rounding
    return math.ceil(max(candidates) * 100 - 1e-6) / 100


def _percentile(values: list[float], q: float) -> float:
    s = sorted(values)
    if len(s) == 1:
        return s[0]
    pos = (len(s) - 1) * q
    lo, hi = math.floor(pos), math.ceil(pos)
    return s[lo] + (s[hi] - s[lo]) * (pos - lo)


def market_reference(comparable_prices: list[float], sold_prices: list[float] | None = None) -> dict:
    """Summarise comparables. Sold prices are better evidence than asking prices."""
    sold_prices = sold_prices or []
    basis = sold_prices if len(sold_prices) >= 3 else comparable_prices
    if not basis:
        return {"n": 0, "basis": "none"}
    return {
        "n": len(basis),
        "basis": "sold" if basis is sold_prices else "asking",
        "p25": round(_percentile(basis, 0.25), 2),
        "median": round(median(basis), 2),
        "p75": round(_percentile(basis, 0.75), 2),
        "min": round(min(basis), 2),
        "max": round(max(basis), 2),
    }


def confidence_from(ref: dict) -> str:
    n = ref.get("n", 0)
    if n >= 8 and ref.get("basis") == "sold":
        return "high"
    if n >= 5:
        return "medium"
    return "low"


def price_product(
    costs: CostInputs,
    fees: ChannelFees,
    pol: PricingPolicy,
    comparable_prices: list[float],
    sold_prices: list[float] | None = None,
) -> PricingResult:
    """Full pricing analysis with aggressive / balanced / premium strategies."""
    cost = unit_cost(costs)
    ref = market_reference(comparable_prices, sold_prices)
    min_p = min_acceptable_price(cost, fees, pol)

    if ref["n"] > 0:
        raw = {
            "aggressive": ref["p25"] * pol.aggressive_undercut,
            "balanced": ref["median"],
            "premium": ref["p75"],
        }
    else:  # no market evidence: cost-plus fallback, flagged low confidence
        raw = {k: cost * m for k, m in pol.fallback_markup.items()}

    strategies = {k: breakdown(round(v, 2), cost, fees, pol) for k, v in raw.items()}

    recommended = None
    for name in ("balanced", "aggressive", "premium"):
        if strategies[name].viable:
            recommended = name
            break

    gate_failures: list[str] = []
    if min_p is None:
        gate_failures.append("fees/returns make any price unprofitable")
    if recommended is None:
        gate_failures.append(
            "no strategy meets the margin gates at market prices"
            + (f" (needs >= EUR {min_p:.2f})" if min_p else "")
        )
    conf = confidence_from(ref) if ref["n"] else "low"
    return PricingResult(
        unit_cost=cost,
        min_price=min_p,
        market_reference=ref,
        strategies=strategies,
        recommended_strategy=recommended,
        recommended_price=strategies[recommended].price if recommended else None,
        viable=recommended is not None,
        confidence=conf,
        gate_failures=gate_failures,
    )
