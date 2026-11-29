"""Analysis service: runs pricing + scoring + gates for one product against the DB."""
from sqlalchemy.orm import Session

from ..core import pricing, scoring
from ..models import Product, utcnow
from . import capital_service, catalog, settings_store

POST_APPROVAL = ("approved", "purchased", "listed", "ordered")


def pricing_policy(db: Session, return_rate: float) -> pricing.PricingPolicy:
    g = lambda k: settings_store.get(db, k)  # noqa: E731
    return pricing.PricingPolicy(
        min_margin_pct=float(g("pricing.min_margin_pct")),
        min_profit_abs=float(g("pricing.min_profit_abs")),
        min_roi=float(g("pricing.min_roi")),
        return_rate=return_rate,
        return_shipping_cost=float(g("pricing.return_shipping_cost")),
        return_loss_fraction=float(g("pricing.return_loss_fraction")),
        aggressive_undercut=float(g("pricing.aggressive_undercut")),
        fallback_markup=dict(g("pricing.fallback_markup")),
    )


def channel_fees(ch: dict) -> pricing.ChannelFees:
    return pricing.ChannelFees(
        seller_fee_pct=float(ch.get("seller_fee_pct", 0)),
        seller_fee_fixed=float(ch.get("seller_fee_fixed", 0)),
        payment_fee_pct=float(ch.get("payment_fee_pct", 0)),
        outbound_shipping_cost=0.0 if ch.get("buyer_pays_shipping") else float(ch.get("outbound_shipping_cost", 0)),
    )


def policy_violations(p: Product, ch: dict) -> list[str]:
    out = []
    if p.fulfilment_mode == "dropship":
        ds = ch.get("allows_dropship")
        sup = p.supplier
        if ds is False:
            out.append(f"{ch['label']} does not allow dropshipping (buy-first only)")
        elif ds == "wholesale_only" and not (sup and sup.is_wholesale and sup.dropship_agreement):
            out.append(f"{ch['label']} allows dropshipping only from a wholesale supplier with an agreement")
    return out


def analyze(db: Session, p: Product) -> Product:
    ch = catalog.channel(p.target_channel)
    cat = catalog.category(p.category)
    risk = scoring.return_risk(cat["return_risk"], bool(p.verified_condition or p.source_condition))
    pol = pricing_policy(db, risk)
    fees = channel_fees(ch)
    comps = [c for c in p.comparables if c.channel == p.target_channel] or list(p.comparables)
    asking = [c.price for c in comps]
    sold = [c.price for c in comps if c.sold]
    cost_in = pricing.CostInputs(
        acquisition_price=p.actual_cost if (p.owned and p.actual_cost is not None) else p.price,
        inbound_shipping=0.0 if (p.owned and p.actual_cost is not None) else (p.inbound_shipping or 0.0),
        packaging_cost=float(settings_store.get(db, "pricing.packaging_cost")),
        ops_cost_per_unit=float(settings_store.get(db, "pricing.ops_cost_per_unit")),
    )
    res = pricing.price_product(cost_in, fees, pol, asking, sold)

    cap = capital_service.summary(db)
    rec = res.strategies.get(res.recommended_strategy or "balanced")
    ref = res.market_reference
    if ref.get("n") and ref["max"] > ref["min"]:
        pos = (rec.price - ref["min"]) / (ref["max"] - ref["min"])
    else:
        pos = 0.5
    hours = None
    if p.last_checked_at:
        hours = (utcnow() - p.last_checked_at).total_seconds() / 3600
    supplier_rel = p.supplier.reliability if p.supplier else 0.5
    n_sold = sum(1 for c in comps if c.sold)
    n_active = len(comps) - n_sold

    inputs = scoring.ScoringInputs(
        margin_pct=rec.margin_pct, roi=rec.roi, sold_count=n_sold, active_count=n_active,
        category_base_days=cat["base_days"], category_return_risk=cat["return_risk"],
        condition_known=bool(p.verified_condition or p.source_condition),
        available=p.available or p.owned, hours_since_check=hours,
        stale_after_hours=float(settings_store.get(db, "monitor.stale_after_hours")),
        total_shipping=(p.inbound_shipping or 0.0) + fees.outbound_shipping_cost,
        resale_price=rec.price, supplier_reliability=supplier_rel,
        unit_cost=res.unit_cost, max_item_capital=cap["max_item_capital"], price_position=max(0.0, min(1.0, pos)),
    )
    params = scoring.ScoringParams(
        weights=dict(settings_store.get(db, "scoring.weights")),
        target_margin_pct=float(settings_store.get(db, "scoring.target_margin_pct")),
        target_roi=float(settings_store.get(db, "scoring.target_roi")),
        demand_target_sold=int(settings_store.get(db, "scoring.demand_target_sold")),
        competition_ceiling=int(settings_store.get(db, "scoring.competition_ceiling")),
        max_days_to_sell=float(settings_store.get(db, "scoring.max_days_to_sell")),
    )
    sub = scoring.subscores(inputs, params)
    score = scoring.total_score(sub, params.weights)

    gates = list(res.gate_failures)
    if not p.owned and res.unit_cost > cap["max_item_capital"]:
        gates.append(f"unit cost EUR {res.unit_cost:.2f} exceeds per-item capital cap EUR {cap['max_item_capital']:.2f}")
    if not p.available and not p.owned:
        gates.append("source item unavailable")
    gates += policy_violations(p, ch)

    risks = []
    if res.confidence == "low":
        risks.append({"level": "warning", "code": "low_data", "message": "Few market comparables: resale price is an estimate"})
    if supplier_rel < float(settings_store.get(db, "risk.min_supplier_reliability")):
        risks.append({"level": "warning", "code": "supplier", "message": f"Low supplier reliability ({supplier_rel:.0%})"})
    if not (p.verified_condition or p.source_condition):
        risks.append({"level": "warning", "code": "condition_unknown", "message": "Condition unknown"})
    if p.image_rights == "source_only":
        risks.append({"level": "info", "code": "images", "message": "Source photos not reusable: you must take your own photos"})
    if cat["return_risk"] >= 0.2:
        risks.append({"level": "info", "code": "returns", "message": f"Category return risk {cat['return_risk']:.0%}"})
    if ch.get("verified") is False:
        risks.append({"level": "info", "code": "fees_unverified", "message": f"Fee profile for {ch['label']} not verified"})

    p.pricing = res.to_dict()
    p.subscores = sub
    p.score = score
    p.demand = {"sold": n_sold, "active": n_active, "sell_through": sub["_sell_through"],
                "est_days_to_sell": sub["_est_days_to_sell"], "basis": ref.get("basis")}
    p.risks = risks
    p.gate_failures = gates
    p.est_resale_price = ref.get("median") or rec.price
    p.recommended_price = res.recommended_price
    p.min_price = res.min_price
    p.est_profit = rec.net_profit
    p.margin_pct = rec.margin_pct
    p.data_confidence = res.confidence
    p.analyzed_at = utcnow()

    if gates:
        if p.status in POST_APPROVAL:
            p.status = "blocked"
        elif p.status in ("identified", "analyzed", "rejected"):
            p.status = "rejected"
    else:
        if p.status in ("identified", "rejected"):
            p.status = "analyzed"
        elif p.status == "blocked":
            # Was blocked by a gate that cleared; return to analyzed (requires re-approval).
            p.status = "purchased" if p.owned else "analyzed"
    return p
