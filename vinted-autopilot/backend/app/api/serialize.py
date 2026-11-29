"""Model -> JSON dict serialisers (explicit, so the API contract is visible)."""
from ..core.order_states import LABELS, next_suggested
from ..core import listing_gen
from ..models import Alert, Listing, Order, Product, PurchaseRequest, Supplier


def _dt(v):
    return v.isoformat() + "Z" if v else None


def supplier(s: Supplier | None, full: bool = False) -> dict | None:
    if not s:
        return None
    d = {"id": s.id, "name": s.name, "platform": s.platform, "url": s.url, "rating": s.rating,
         "rating_count": s.rating_count, "reliability": s.reliability, "avg_ship_days": s.avg_ship_days,
         "return_policy": s.return_policy, "is_wholesale": s.is_wholesale,
         "dropship_agreement": s.dropship_agreement, "orders_ok": s.orders_ok, "orders_failed": s.orders_failed,
         "notes": s.notes, "is_demo": s.is_demo, "created_at": _dt(s.created_at)}
    if full:
        d["products"] = [product(p) for p in s.products]
    return d


def product(p: Product, full: bool = False) -> dict:
    d = {
        "id": p.id, "title": p.title, "brand": p.brand, "category": p.category, "connector": p.connector,
        "source_url": p.source_url, "image_url": p.image_url, "image_rights": p.image_rights,
        "own_images": p.own_images or [], "price": p.price, "inbound_shipping": p.inbound_shipping,
        "currency": p.currency, "available": p.available, "source_condition": p.source_condition,
        "verified_condition": p.verified_condition, "size": p.size, "color": p.color,
        "target_channel": p.target_channel, "fulfilment_mode": p.fulfilment_mode, "status": p.status,
        "owned": p.owned, "actual_cost": p.actual_cost, "score": p.score, "est_resale_price": p.est_resale_price,
        "recommended_price": p.recommended_price, "min_price": p.min_price, "est_profit": p.est_profit,
        "margin_pct": p.margin_pct, "data_confidence": p.data_confidence, "demand": p.demand or {},
        "risks": p.risks or [], "gate_failures": p.gate_failures or [], "is_demo": p.is_demo,
        "supplier": supplier(p.supplier), "last_checked_at": _dt(p.last_checked_at),
        "analyzed_at": _dt(p.analyzed_at), "created_at": _dt(p.created_at),
    }
    if full:
        d |= {
            "description": p.description, "attributes": p.attributes or {}, "subscores": p.subscores or {},
            "pricing": p.pricing or {},
            "comparables": [{"id": c.id, "channel": c.channel, "title": c.title, "price": c.price, "sold": c.sold,
                             "url": c.url, "source": c.source, "observed_at": _dt(c.observed_at)} for c in p.comparables],
            "price_history": [{"price": h.price, "inbound_shipping": h.inbound_shipping, "available": h.available,
                               "source": h.source, "observed_at": _dt(h.observed_at)} for h in p.price_history],
            "listings": [listing(l) for l in p.listings],
        }
    return d


def listing(l: Listing, with_export: bool = False) -> dict:
    d = {"id": l.id, "product_id": l.product_id, "channel": l.channel, "title": l.title,
         "description": l.description, "category": l.category, "attributes": l.attributes or {},
         "keywords": l.keywords or [], "condition_text": l.condition_text, "price": l.price,
         "strategy": l.strategy, "shipping_info": l.shipping_info, "images": l.images or [], "status": l.status,
         "compliance_issues": l.compliance_issues or [], "external_url": l.external_url,
         "published_at": _dt(l.published_at), "paused_reason": l.paused_reason,
         "created_at": _dt(l.created_at), "updated_at": _dt(l.updated_at)}
    if l.product is not None:
        d["product"] = {"id": l.product.id, "title": l.product.title, "min_price": l.product.min_price,
                        "status": l.product.status, "is_demo": l.product.is_demo,
                        "image_url": l.product.image_url, "own_images": l.product.own_images or [],
                        "pricing": (l.product.pricing or {}).get("strategies", {})}
    if with_export:
        d["export_text"] = listing_gen.export_text(d)
    return d


def order(o: Order, full: bool = False) -> dict:
    d = {"id": o.id, "code": o.code, "product_id": o.product_id, "listing_id": o.listing_id, "channel": o.channel,
         "product_title": o.product.title if o.product else None, "buyer_ref": o.buyer_ref,
         "sale_price": o.sale_price, "acquisition_cost": o.acquisition_cost, "fees": o.fees,
         "outbound_shipping_cost": o.outbound_shipping_cost, "margin": o.margin, "status": o.status,
         "status_label": LABELS.get(o.status, o.status), "carrier": o.carrier,
         "tracking_number": o.tracking_number, "delivery_info": o.delivery_info, "ship_by": _dt(o.ship_by),
         "delivered_at": _dt(o.delivered_at), "is_demo": o.is_demo, "created_at": _dt(o.created_at),
         "updated_at": _dt(o.updated_at),
         "next_suggested": next_suggested(o.status, bool(o.product and o.product.owned))}
    if full:
        d["events"] = [{"from": e.from_status, "to": e.to_status, "note": e.note, "actor": e.actor,
                        "at": _dt(e.at)} for e in o.events]
    return d


def purchase(pr: PurchaseRequest) -> dict:
    return {"id": pr.id, "product_id": pr.product_id, "order_id": pr.order_id, "amount": pr.amount,
            "executed_amount": pr.executed_amount, "status": pr.status, "reason": pr.reason,
            "capital_check": pr.capital_check or {}, "created_by": pr.created_by, "created_at": _dt(pr.created_at),
            "decided_at": _dt(pr.decided_at), "executed_at": _dt(pr.executed_at),
            "product": {"id": pr.product.id, "title": pr.product.title, "source_url": pr.product.source_url,
                        "connector": pr.product.connector, "score": pr.product.score,
                        "is_demo": pr.product.is_demo} if pr.product else None}


def alert(a: Alert) -> dict:
    return {"id": a.id, "severity": a.severity, "kind": a.kind, "message": a.message,
            "entity_type": a.entity_type, "entity_id": a.entity_id, "source": a.source, "status": a.status,
            "created_at": _dt(a.created_at), "resolved_at": _dt(a.resolved_at)}
