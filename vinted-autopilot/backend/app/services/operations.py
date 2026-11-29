"""Business operations: approvals, purchase requests, listings, orders.

Safety invariants enforced here (and tested):
  * No money moves without a human: purchase requests start `pending_approval`;
    `execute` only records a payment the operator already made manually.
  * Capital rules are re-checked at approval time.
  * Blocked / non-viable products cannot be approved, listed, or sold.
"""
from __future__ import annotations

from datetime import timedelta

from sqlalchemy.orm import Session

from ..core import listing_gen, order_states
from ..core.scoring import supplier_reliability
from ..models import LedgerEntry, Listing, Order, OrderEvent, Product, PurchaseRequest, utcnow
from . import activity, analysis, capital_service, catalog, settings_store


class OperationError(ValueError):
    pass


# ---------------------------------------------------------------- products
def approve_product(db: Session, p: Product, actor: str = "operator") -> PurchaseRequest | None:
    if p.status not in ("analyzed",):
        raise OperationError(f"only analyzed products can be approved (status: {p.status})")
    analysis.analyze(db, p)  # re-run with latest data
    if p.gate_failures:
        raise OperationError("product fails gates: " + "; ".join(p.gate_failures))
    p.status = "approved"
    p.approved_at = utcnow()
    activity.log(db, actor, f"Product #{p.id} approved (score {p.score})", product_id=p.id)
    if p.fulfilment_mode == "buy_first":
        amount = round(p.price + (p.inbound_shipping or 0), 2)
        return create_purchase_request(db, p, amount, reason="Buy-first: acquire item before listing", actor=actor)
    return None


def reject_product(db: Session, p: Product, reason: str, actor: str = "operator") -> None:
    if p.status in ("purchased", "listed", "ordered", "sold"):
        raise OperationError("cannot reject a product already purchased or sold")
    p.status = "rejected"
    p.gate_failures = list(p.gate_failures or []) + [f"rejected by {actor}: {reason}"]
    for pr in db.query(PurchaseRequest).filter(PurchaseRequest.product_id == p.id,
                                               PurchaseRequest.status.in_(("pending_approval", "approved"))):
        pr.status = "cancelled"
        pr.decided_at = utcnow()
    activity.log(db, actor, f"Product #{p.id} rejected: {reason}", product_id=p.id)


# ------------------------------------------------------- purchase requests
def create_purchase_request(db: Session, p: Product, amount: float, *, order: Order | None = None,
                            reason: str = "", actor: str = "system") -> PurchaseRequest:
    open_pr = (db.query(PurchaseRequest)
               .filter(PurchaseRequest.product_id == p.id,
                       PurchaseRequest.status.in_(("pending_approval", "approved"))).first())
    if open_pr:
        return open_pr
    chk = capital_service.check(db, amount)
    pr = PurchaseRequest(product_id=p.id, order_id=order.id if order else None, amount=amount,
                         reason=reason, capital_check=chk.to_dict(), created_by=actor)
    db.add(pr)
    db.flush()
    sev = "warning" if chk.allowed else "critical"
    activity.raise_alert(
        db, severity=sev, kind="purchase_approval_needed", source=actor, entity_type="purchase_request",
        entity_id=pr.id,
        message=(f"Approval needed: buy '{p.title[:60]}' for EUR {amount:.2f}"
                 + ("" if chk.allowed else " — CAPITAL RULES FAIL: " + "; ".join(chk.reasons))),
    )
    return pr


def decide_purchase(db: Session, pr: PurchaseRequest, approve: bool, actor: str = "operator",
                    note: str | None = None) -> PurchaseRequest:
    if pr.status != "pending_approval":
        raise OperationError(f"request is {pr.status}")
    if approve:
        chk = capital_service.check(db, pr.amount, already_committed=True)
        pr.capital_check = chk.to_dict()
        if not chk.allowed and not pr.order_id:
            raise OperationError("capital rules fail: " + "; ".join(chk.reasons))
        if pr.product.status in ("blocked", "rejected"):
            raise OperationError(f"product is {pr.product.status}")
        pr.status = "approved"
    else:
        pr.status = "rejected"
        if pr.product.status == "approved":
            pr.product.status = "analyzed"
    pr.decided_at = utcnow()
    activity.resolve_alerts(db, "purchase_approval_needed", "purchase_request", pr.id)
    activity.log(db, actor, f"Purchase request #{pr.id} {'approved' if approve else 'rejected'}"
                 + (f": {note}" if note else ""), purchase_request_id=pr.id)
    return pr


def execute_purchase(db: Session, pr: PurchaseRequest, executed_amount: float, actor: str = "operator") -> PurchaseRequest:
    """Record that the operator PAID manually on the source platform."""
    if pr.status != "approved":
        raise OperationError("only approved requests can be marked executed")
    if executed_amount <= 0:
        raise OperationError("executed amount must be positive")
    p = pr.product
    pr.status, pr.executed_amount, pr.executed_at = "executed", round(executed_amount, 2), utcnow()
    db.add(LedgerEntry(kind="purchase", amount=-round(executed_amount, 2), product_id=p.id, order_id=pr.order_id,
                       note=f"Source purchase PR#{pr.id}", is_demo=p.is_demo))
    p.actual_cost = round(executed_amount, 2)
    if p.supplier:
        p.supplier.orders_ok = (p.supplier.orders_ok or 0) + 1
        _refresh_reliability(p.supplier)
    if executed_amount > pr.amount * 1.05:
        activity.raise_alert(db, severity="warning", kind="purchase_overrun", source=actor, entity_type="product",
                             entity_id=p.id, message=f"Paid EUR {executed_amount:.2f} vs approved EUR {pr.amount:.2f} for #{p.id}")
    if pr.order_id:
        order = db.get(Order, pr.order_id)
        order.acquisition_cost = round(executed_amount, 2)
        _recompute_margin(order)
        transition_order(db, order, "source_purchase_confirmed", note=f"Paid EUR {executed_amount:.2f}", actor=actor)
    else:
        p.status = "purchased"
    activity.log(db, actor, f"Purchase #{pr.id} executed manually: EUR {executed_amount:.2f}", product_id=p.id)
    return pr


def fail_purchase(db: Session, pr: PurchaseRequest, reason: str, actor: str = "operator") -> PurchaseRequest:
    if pr.status not in ("pending_approval", "approved"):
        raise OperationError(f"request is {pr.status}")
    pr.status, pr.decided_at = "cancelled", utcnow()
    p = pr.product
    if p.supplier:
        p.supplier.orders_failed = (p.supplier.orders_failed or 0) + 1
        _refresh_reliability(p.supplier)
    if pr.order_id:
        activity.raise_alert(db, severity="critical", kind="source_purchase_failed", source=actor,
                             entity_type="order", entity_id=pr.order_id,
                             message=f"Source purchase impossible for order #{pr.order_id}: {reason}. Cancel and refund the buyer.")
    elif p.status == "approved":
        p.status = "analyzed"
    activity.log(db, actor, f"Purchase #{pr.id} failed: {reason}", level="warning")
    return pr


def mark_received(db: Session, p: Product, verified_condition: str, notes: str | None = None) -> Product:
    """Operator received and inspected the item: it is now owned with a verified condition."""
    if p.status not in ("purchased", "listed", "blocked") and not p.actual_cost:
        raise OperationError("item has not been purchased")
    if verified_condition not in listing_gen.CONDITION_IT:
        raise OperationError("invalid condition")
    p.owned = True
    p.verified_condition = verified_condition
    if notes:
        p.attributes = {**(p.attributes or {}), "condition_notes": notes}
    activity.log(db, "operator", f"Product #{p.id} received, condition {verified_condition}")
    return p


def _refresh_reliability(s) -> None:
    s.reliability = supplier_reliability(s.rating, s.rating_count, s.orders_ok or 0, s.orders_failed or 0)


# ---------------------------------------------------------------- listings
def _product_dict(p: Product) -> dict:
    sup = p.supplier
    attrs = dict(p.attributes or {})
    return {
        "title": p.title, "brand": p.brand, "category": p.category, "size": p.size, "color": p.color,
        "description": p.description, "source_condition": p.source_condition,
        "verified_condition": p.verified_condition, "attributes": attrs,
        "condition_notes": attrs.get("condition_notes"), "operator_notes": attrs.get("operator_notes"),
        "image_rights": p.image_rights, "image_url": p.image_url, "own_images": p.own_images or [],
        "owned": p.owned, "fulfilment_mode": p.fulfilment_mode,
        "supplier_is_wholesale_with_agreement": bool(sup and sup.is_wholesale and sup.dropship_agreement),
    }


def build_listing(db: Session, p: Product, strategy: str | None = None, channel: str | None = None) -> Listing:
    if p.status in ("rejected", "blocked", "identified"):
        raise OperationError(f"cannot prepare a listing for a {p.status} product")
    channel = channel or p.target_channel
    ch = catalog.channel(channel)
    strategies = (p.pricing or {}).get("strategies", {})
    strategy = strategy or (p.pricing or {}).get("recommended_strategy") or "balanced"
    if strategy not in strategies:
        raise OperationError(f"unknown strategy {strategy}")
    price = strategies[strategy]["price"]
    if p.min_price and price < p.min_price:
        price = p.min_price
    draft = listing_gen.generate(product=_product_dict(p), channel=channel, channel_cfg=ch,
                                 category_cfg=catalog.category(p.category), price=price)
    lst = (db.query(Listing).filter(Listing.product_id == p.id, Listing.channel == channel,
                                    Listing.status.in_(("draft", "needs_input", "ready", "paused"))).first())
    if not lst:
        lst = Listing(product_id=p.id, channel=channel)
        db.add(lst)
    lst.title, lst.description, lst.category = draft.title, draft.description, draft.category
    lst.attributes, lst.keywords, lst.condition_text = draft.attributes, draft.keywords, draft.condition_text
    lst.shipping_info, lst.images, lst.price, lst.strategy = draft.shipping_info, draft.images, price, strategy
    lst.compliance_issues = draft.issues
    lst.status = "needs_input" if draft.blocking else "ready"
    db.flush()
    return lst


def update_listing(db: Session, lst: Listing, data: dict) -> Listing:
    if lst.status in ("published", "sold", "withdrawn"):
        allowed = {"price"} if lst.status == "published" else set()
        if set(data) - allowed:
            raise OperationError(f"listing is {lst.status}")
    p = lst.product
    if "price" in data and data["price"] is not None:
        if p.min_price and data["price"] < p.min_price:
            raise OperationError(f"price below minimum acceptable EUR {p.min_price:.2f}")
        lst.price = round(float(data["price"]), 2)
    for k in ("title", "description", "category"):
        if data.get(k):
            setattr(lst, k, data[k])
    if "keywords" in data and data["keywords"] is not None:
        lst.keywords = data["keywords"]
    # Re-check compliance on edited text
    if lst.status not in ("published", "sold", "withdrawn"):
        authenticity = bool((p.attributes or {}).get("authenticity_verified"))
        structural = [i for i in lst.compliance_issues or [] if i["code"] != "unverified_claim"]
        lst.compliance_issues = structural + listing_gen.find_risky_claims(
            lst.title + "\n" + lst.description, p.verified_condition, authenticity)
        lst.status = "needs_input" if any(i["level"] == "blocking" for i in lst.compliance_issues) else "ready"
    return lst


def mark_published(db: Session, lst: Listing, external_url: str | None, actor: str = "operator") -> Listing:
    """The operator published the listing on the platform (manually) and records it."""
    if lst.status != "ready":
        raise OperationError(f"listing must be 'ready' (is {lst.status}); resolve compliance issues first")
    if lst.product.status in ("blocked", "rejected"):
        raise OperationError(f"product is {lst.product.status}")
    lst.status, lst.external_url, lst.published_at = "published", external_url, utcnow()
    lst.product.status = "listed"
    activity.log(db, actor, f"Listing #{lst.id} published on {lst.channel}", listing_id=lst.id)
    return lst


def pause_listing(db: Session, lst: Listing, reason: str, actor: str = "system") -> None:
    if lst.status in ("published", "ready", "needs_input", "draft"):
        lst.status, lst.paused_reason = "paused", reason
        activity.log(db, actor, f"Listing #{lst.id} paused: {reason}", level="warning")


# ------------------------------------------------------------------ orders
def _next_code(db: Session) -> str:
    n = (db.query(Order).count() or 0) + 1
    while db.query(Order).filter(Order.code == f"ORD-{n:04d}").first():
        n += 1
    return f"ORD-{n:04d}"


def _recompute_margin(o: Order) -> None:
    o.margin = round(o.sale_price - o.fees - o.outbound_shipping_cost - o.acquisition_cost, 2)


def create_order(db: Session, lst: Listing, sale_price: float, buyer_ref: str | None = None,
                 delivery_info: str | None = None, actor: str = "operator") -> Order:
    p = lst.product
    if lst.status != "published":
        raise OperationError("orders can only be recorded for published listings")
    if p.status == "blocked":
        raise OperationError("product is blocked (margin/availability). Resolve before accepting a sale.")
    ch = catalog.channel(lst.channel)
    fees = round(sale_price * (ch.get("seller_fee_pct", 0) + ch.get("payment_fee_pct", 0))
                 + ch.get("seller_fee_fixed", 0), 2)
    out_ship = 0.0 if ch.get("buyer_pays_shipping") else float(ch.get("outbound_shipping_cost", 0))
    pkg = float(settings_store.get(db, "pricing.packaging_cost")) + float(settings_store.get(db, "pricing.ops_cost_per_unit"))
    acq = (p.actual_cost if p.actual_cost is not None else p.price + (p.inbound_shipping or 0)) + pkg
    o = Order(code=_next_code(db), product_id=p.id, listing_id=lst.id, channel=lst.channel, buyer_ref=buyer_ref,
              sale_price=round(sale_price, 2), fees=fees, outbound_shipping_cost=out_ship,
              acquisition_cost=round(acq, 2), delivery_info=delivery_info, is_demo=p.is_demo,
              ship_by=utcnow() + timedelta(days=int(settings_store.get(db, "orders.ship_by_days"))))
    _recompute_margin(o)
    db.add(o)
    db.flush()
    db.add(OrderEvent(order=o, from_status=None, to_status="order_received", actor=actor, note=f"Sale EUR {sale_price:.2f}"))
    lst.status = "sold"
    p.status = "ordered"
    if o.margin < 0:
        activity.raise_alert(db, severity="critical", kind="negative_margin", source=actor, entity_type="order",
                             entity_id=o.id, message=f"{o.code} has negative margin EUR {o.margin:.2f}")
    if not p.owned:
        amount = round(p.price + (p.inbound_shipping or 0), 2)
        create_purchase_request(db, p, amount, order=o, reason=f"Dropship source purchase for {o.code}", actor=actor)
        transition_order(db, o, "source_purchase_pending", note="Awaiting approval of source purchase", actor="system")
    activity.log(db, actor, f"Order {o.code} recorded: EUR {sale_price:.2f}", order_id=o.id)
    return o


def transition_order(db: Session, o: Order, target: str, *, note: str | None = None, actor: str = "operator",
                     tracking_number: str | None = None, carrier: str | None = None) -> Order:
    if tracking_number:
        o.tracking_number = tracking_number
    if carrier:
        o.carrier = carrier
    p = o.product
    owned = p.owned or (o.status == "source_purchase_confirmed")
    try:
        order_states.validate_transition(o.status, target, owned=owned, tracking_number=o.tracking_number)
    except order_states.TransitionError as e:
        raise OperationError(str(e)) from e
    if target == "source_purchase_confirmed":
        pr = (db.query(PurchaseRequest).filter(PurchaseRequest.order_id == o.id,
                                               PurchaseRequest.status == "executed").first())
        if not pr:
            raise OperationError("no executed purchase request for this order")
    prev = o.status
    o.status = target
    db.add(OrderEvent(order=o, from_status=prev, to_status=target, note=note, actor=actor))

    if target == "delivered":
        o.delivered_at = utcnow()
        db.add(LedgerEntry(kind="sale", amount=o.sale_price, order_id=o.id, product_id=p.id,
                           note=f"{o.code} sale", is_demo=o.is_demo))
        if o.fees:
            db.add(LedgerEntry(kind="fee", amount=-o.fees, order_id=o.id, note=f"{o.code} platform fees", is_demo=o.is_demo))
        # Packaging/ops costs are part of the order margin; book them so cash matches margins.
        ops = round(o.acquisition_cost - (p.actual_cost or 0), 2) if p.actual_cost is not None else 0
        if ops > 0:
            db.add(LedgerEntry(kind="ops", amount=-ops, order_id=o.id, note=f"{o.code} packaging/ops",
                               is_demo=o.is_demo))
        if o.outbound_shipping_cost:
            db.add(LedgerEntry(kind="shipping", amount=-o.outbound_shipping_cost, order_id=o.id,
                               note=f"{o.code} shipping", is_demo=o.is_demo))
        p.status = "sold"
        activity.resolve_alerts(db, "order_delay", "order", o.id)
    elif target == "cancelled":
        for pr in db.query(PurchaseRequest).filter(PurchaseRequest.order_id == o.id,
                                                   PurchaseRequest.status.in_(("pending_approval", "approved"))):
            pr.status, pr.decided_at = "cancelled", utcnow()
        if p.owned or p.actual_cost:
            p.status = "purchased"  # item still in hand (or must be resold/refunded) — relist
            if not p.owned:
                activity.raise_alert(db, severity="warning", kind="cancelled_after_purchase", source=actor,
                                     entity_type="order", entity_id=o.id,
                                     message=f"{o.code} cancelled after source purchase: arrange return or resale")
        else:
            p.status = "analyzed"
        if o.listing_id:
            lst = db.get(Listing, o.listing_id)
            if lst:
                lst.status = "paused"
                lst.paused_reason = f"{o.code} cancelled — review and republish"
    elif target == "returned":
        if prev in ("delivered", "after_sales"):
            db.add(LedgerEntry(kind="refund", amount=-o.sale_price + o.fees, order_id=o.id,
                               note=f"{o.code} refund (fees assumed refunded)", is_demo=o.is_demo))
        p.status, p.owned = "purchased", True
        activity.raise_alert(db, severity="warning", kind="order_returned", source=actor, entity_type="order",
                             entity_id=o.id, message=f"{o.code} returned: inspect item and relist")
    activity.log(db, actor, f"{o.code}: {prev} -> {target}" + (f" ({note})" if note else ""), order_id=o.id)
    return o
