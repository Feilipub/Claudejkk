"""REST API. All routes require the bearer token when ADMIN_TOKEN is set."""
from __future__ import annotations

import csv
import io
from datetime import timedelta
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field
from sqlalchemy import func
from sqlalchemy.orm import Session

from ..agents import scheduler
from ..agents.agents import ALL, PIPELINE_ORDER
from ..agents.base import execute
from ..connectors import registry
from ..connectors.base import ConnectorError, RawComparable, RawOffer
from ..connectors.manual import parse_csv
from ..core import capital as capital_core
from ..core.listing_gen import CONDITION_IT
from ..core.order_states import PIPELINE
from ..db import get_db
from ..models import (
    AgentRun, Alert, FinanceSnapshot, LedgerEntry, Listing, LogEntry, Order, Product, PurchaseRequest,
    SearchQuery, Supplier, utcnow,
)
from ..security import auth_required, require_auth
from ..services import activity, analysis, capital_service, catalog, notify, operations, products, settings_store
from . import serialize as S

public = APIRouter(prefix="/api")
router = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


def _get(db: Session, model, id_: int):
    obj = db.get(model, id_)
    if not obj:
        raise HTTPException(404, f"{model.__name__} {id_} not found")
    return obj


def _op(fn, *a, **kw):
    try:
        return fn(*a, **kw)
    except (operations.OperationError, KeyError, ValueError) as e:
        raise HTTPException(400, str(e).strip("'\"")) from e


# ------------------------------------------------------------------ public
@public.get("/health")
def health():
    return {"ok": True, "time": utcnow().isoformat() + "Z"}


@public.get("/meta")
def meta():
    return {
        "auth_required": auth_required(),
        "channels": catalog.channels(),
        "categories": {k: v["label"] for k, v in catalog.categories().items()},
        "conditions": CONDITION_IT,
        "pipeline": [{"key": k, "label": l, "scope": s} for k, l, s in PIPELINE],
        "notifications_enabled": notify.enabled(),
    }


@router.get("/auth/check")
def auth_check():
    return {"ok": True}


# --------------------------------------------------------------- dashboard
@router.get("/dashboard")
def dashboard(db: Session = Depends(get_db)):
    cap = capital_service.summary(db)
    count = lambda q: q.scalar() or 0  # noqa: E731
    delivered = db.query(Order).filter(Order.status.in_(("delivered", "after_sales"))).all()
    all_orders = db.query(Order).count()
    failed = db.query(Order).filter(Order.status.in_(("cancelled", "returned"))).count()
    sales = sum(o.sale_price for o in delivered)
    profit = sum(o.margin for o in delivered)
    margins = [o.margin / o.sale_price for o in delivered if o.sale_price]
    status_counts = dict(db.query(Product.status, func.count(Product.id)).group_by(Product.status).all())
    injected = count(db.query(func.coalesce(func.sum(LedgerEntry.amount), 0.0))
                     .filter(LedgerEntry.kind.in_(("capital_in", "withdrawal"))))
    alerts = db.query(Alert).filter(Alert.status == "open").order_by(Alert.created_at.desc()).limit(8).all()
    sev = dict(db.query(Alert.severity, func.count(Alert.id)).filter(Alert.status == "open")
               .group_by(Alert.severity).all())
    top = (db.query(Product).filter(Product.status == "analyzed").order_by(Product.score.desc()).limit(5).all())
    pending = db.query(PurchaseRequest).filter(PurchaseRequest.status == "pending_approval").count()
    snaps = db.query(FinanceSnapshot).order_by(FinanceSnapshot.day).limit(90).all()
    return {
        "capital": cap,
        "capital_injected": injected,
        "sales": round(sales, 2),
        "profit": round(profit, 2),
        "orders_total": all_orders,
        "orders_open": db.query(Order).filter(Order.status.notin_(("delivered", "after_sales", "cancelled", "returned"))).count(),
        "success_rate": round(len(delivered) / (len(delivered) + failed), 3) if (len(delivered) + failed) else None,
        "avg_margin_pct": round(sum(margins) / len(margins), 3) if margins else None,
        "products_monitored": sum(v for k, v in status_counts.items() if k in ("analyzed", "approved", "purchased", "listed", "ordered", "blocked")),
        "products_total": sum(status_counts.values()),
        "products_approved": sum(v for k, v in status_counts.items() if k in ("approved", "purchased", "listed", "ordered")),
        "product_status_counts": status_counts,
        "pending_approvals": pending,
        "alerts_open": sev,
        "alerts": [S.alert(a) for a in alerts],
        "top_opportunities": [S.product(p) for p in top],
        "equity_series": [{"day": s.day, "equity": s.equity, "cash": s.cash, "profit": s.profit_cum} for s in snaps],
        "has_demo_data": db.query(Product).filter(Product.is_demo.is_(True)).count() > 0,
    }


# ---------------------------------------------------------------- products
class ProductIn(BaseModel):
    title: str = Field(min_length=3, max_length=300)
    price: float = Field(ge=0)
    platform: str = "manual"
    source_url: str | None = None
    inbound_shipping: float = Field(0.0, ge=0)
    brand: str | None = None
    category: str = "other"
    condition: str | None = None
    size: str | None = None
    color: str | None = None
    description: str | None = None
    image_url: str | None = None
    seller_name: str | None = None
    seller_rating: float | None = Field(None, ge=0, le=5)
    seller_rating_count: int | None = None
    target_channel: str = "vinted"
    fulfilment_mode: Literal["buy_first", "dropship"] = "buy_first"


class ProductPatch(BaseModel):
    title: str | None = None
    brand: str | None = None
    category: str | None = None
    size: str | None = None
    color: str | None = None
    verified_condition: str | None = None
    image_rights: Literal["source_only", "own", "licensed"] | None = None
    own_images: list[str] | None = None
    target_channel: str | None = None
    fulfilment_mode: Literal["buy_first", "dropship"] | None = None
    price: float | None = Field(None, ge=0)  # manual price re-check
    inbound_shipping: float | None = Field(None, ge=0)
    available: bool | None = None
    attributes: dict | None = None


class CompIn(BaseModel):
    title: str
    price: float = Field(gt=0)
    sold: bool = False
    url: str | None = None
    channel: str | None = None


class ImportIn(BaseModel):
    csv: str
    target_channel: str = "vinted"
    fulfilment_mode: Literal["buy_first", "dropship"] = "buy_first"


@router.get("/products")
def list_products(
    db: Session = Depends(get_db), status: str | None = None, q: str | None = None, channel: str | None = None,
    category: str | None = None, min_score: float | None = None, viable: bool | None = None,
    sort: Literal["score", "margin", "profit", "price", "created"] = "score", limit: int = Query(200, le=1000),
):
    qry = db.query(Product)
    if status:
        qry = qry.filter(Product.status.in_(status.split(",")))
    if q:
        qry = qry.filter(Product.title.ilike(f"%{q}%") | Product.brand.ilike(f"%{q}%"))
    if channel:
        qry = qry.filter(Product.target_channel == channel)
    if category:
        qry = qry.filter(Product.category == category)
    if min_score is not None:
        qry = qry.filter(Product.score >= min_score)
    if viable is True:
        qry = qry.filter(Product.status.notin_(("rejected", "blocked", "identified")))
    col = {"score": Product.score, "margin": Product.margin_pct, "profit": Product.est_profit,
           "price": Product.price, "created": Product.created_at}[sort]
    order = col.asc() if sort == "price" else col.desc()
    return [S.product(p) for p in qry.order_by(order.nulls_last()).limit(limit).all()]


@router.get("/products/{pid}")
def get_product(pid: int, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    d = S.product(p, full=True)
    d["purchase_requests"] = [S.purchase(pr) for pr in db.query(PurchaseRequest).filter(PurchaseRequest.product_id == pid)]
    return d


@router.post("/products")
def create_product(body: ProductIn, db: Session = Depends(get_db)):
    if body.condition and body.condition not in CONDITION_IT:
        raise HTTPException(400, "invalid condition")
    import hashlib
    ext = hashlib.sha1(f"{body.source_url}|{body.title}|{body.price}".encode()).hexdigest()[:16]
    offer = RawOffer(external_id=ext, title=body.title, price=body.price, url=body.source_url,
                     inbound_shipping=body.inbound_shipping, brand=body.brand, category=body.category,
                     condition=body.condition, size=body.size, color=body.color, description=body.description,
                     image_url=body.image_url, seller_name=body.seller_name, seller_rating=body.seller_rating,
                     seller_rating_count=body.seller_rating_count)
    p, _ = _op(products.ingest_offer, db, "manual", body.platform, offer, target_channel=body.target_channel,
               fulfilment_mode=body.fulfilment_mode)
    analysis.analyze(db, p)
    activity.log(db, "operator", f"Manual product #{p.id} added", product_id=p.id)
    db.commit()
    return S.product(p, full=True)


@router.post("/products/import")
def import_products(body: ImportIn, db: Session = Depends(get_db)):
    rows, errors = parse_csv(body.csv)
    ids = []
    for platform, offer in rows:
        p, _ = _op(products.ingest_offer, db, "manual", platform, offer, target_channel=body.target_channel,
                   fulfilment_mode=body.fulfilment_mode)
        analysis.analyze(db, p)
        ids.append(p.id)
    activity.log(db, "operator", f"CSV import: {len(ids)} products, {len(errors)} errors")
    db.commit()
    return {"imported": len(ids), "product_ids": ids, "errors": errors}


@router.patch("/products/{pid}")
def patch_product(pid: int, body: ProductPatch, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    data = body.model_dump(exclude_unset=True)
    if "verified_condition" in data and data["verified_condition"] not in CONDITION_IT:
        raise HTTPException(400, "invalid condition")
    if "target_channel" in data:
        _op(catalog.channel, data["target_channel"])
    if "category" in data and data["category"] not in catalog.categories():
        raise HTTPException(400, "invalid category")
    if any(k in data for k in ("price", "inbound_shipping", "available")):
        products.record_price(db, p, data.pop("price", p.price), data.pop("inbound_shipping", p.inbound_shipping),
                              data.pop("available", p.available), "manual")
        activity.resolve_alerts(db, "stale_source", "product", p.id)
    if "attributes" in data:
        data["attributes"] = {**(p.attributes or {}), **data["attributes"]}
    for k, v in data.items():
        setattr(p, k, v)
    if p.status not in ("sold",):
        analysis.analyze(db, p)
        if p.status == "blocked":
            for lst in p.listings:
                operations.pause_listing(db, lst, "margin gates failed after update", "operator")
    db.commit()
    return S.product(p, full=True)


@router.post("/products/{pid}/analyze")
def analyze_product(pid: int, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    analysis.analyze(db, p)
    db.commit()
    return S.product(p, full=True)


@router.post("/products/{pid}/approve")
def approve(pid: int, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    pr = _op(operations.approve_product, db, p)
    db.commit()
    return {"product": S.product(p), "purchase_request": S.purchase(pr) if pr else None}


class ReasonIn(BaseModel):
    reason: str = "not interesting"


@router.post("/products/{pid}/reject")
def reject(pid: int, body: ReasonIn, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    _op(operations.reject_product, db, p, body.reason)
    db.commit()
    return S.product(p)


@router.post("/products/{pid}/comparables")
def add_comps(pid: int, body: list[CompIn], db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    for c in body:
        products.add_comparables(db, p, [RawComparable(title=c.title, price=c.price, sold=c.sold, url=c.url)],
                                 channel=c.channel or p.target_channel, source="manual", replace=False)
    db.flush()
    analysis.analyze(db, p)
    db.commit()
    return S.product(p, full=True)


@router.delete("/products/{pid}/comparables/{cid}")
def delete_comp(pid: int, cid: int, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    p.comparables = [c for c in p.comparables if c.id != cid]
    db.flush()
    analysis.analyze(db, p)
    db.commit()
    return S.product(p, full=True)


class ReceivedIn(BaseModel):
    verified_condition: str
    notes: str | None = None


@router.post("/products/{pid}/received")
def received(pid: int, body: ReceivedIn, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    _op(operations.mark_received, db, p, body.verified_condition, body.notes)
    analysis.analyze(db, p)
    for lst in p.listings:
        if lst.status in ("needs_input", "draft"):
            _op(operations.build_listing, db, p, lst.strategy, lst.channel)
    db.commit()
    return S.product(p, full=True)


class BuildListingIn(BaseModel):
    strategy: Literal["aggressive", "balanced", "premium"] | None = None
    channel: str | None = None


@router.post("/products/{pid}/listing")
def build_listing(pid: int, body: BuildListingIn, db: Session = Depends(get_db)):
    p = _get(db, Product, pid)
    lst = _op(operations.build_listing, db, p, body.strategy, body.channel)
    db.commit()
    return S.listing(lst, with_export=True)


# ----------------------------------------------------------------- scanner
class ScanIn(BaseModel):
    connector: str
    keywords: str = Field(min_length=1)
    max_price: float | None = None
    category: str | None = None
    target_channel: str = "vinted"
    save: bool = False


@router.get("/connectors")
def connectors():
    return [c.status() for c in registry.all_connectors().values()]


@router.post("/scanner/search")
def scan(body: ScanIn, db: Session = Depends(get_db)):
    conn = registry.get(body.connector)
    if not conn or not conn.enabled() or not conn.can_search:
        raise HTTPException(400, f"connector '{body.connector}' cannot search: {conn.notes() if conn else 'unknown'}")
    _op(catalog.channel, body.target_channel)
    try:
        offers = conn.search(body.keywords, max_price=body.max_price, category=body.category)
    except ConnectorError as e:
        raise HTTPException(502, str(e)) from e
    out = []
    for o in offers:
        p, _ = products.ingest_offer(db, conn.key, conn.platform, o, target_channel=body.target_channel,
                                     is_demo=conn.kind == "demo")
        if conn.can_comparables and not p.comparables:
            try:
                products.add_comparables(db, p, conn.comparables(p.title), p.target_channel if conn.kind == "demo" else conn.platform, conn.key)
                db.flush()
            except ConnectorError:
                pass
        analysis.analyze(db, p)
        out.append(p)
    if body.save:
        db.add(SearchQuery(keywords=body.keywords, connector=body.connector, max_price=body.max_price,
                           category=body.category, target_channel=body.target_channel))
    activity.log(db, "operator", f"Scan '{body.keywords}' on {conn.key}: {len(out)} results")
    db.commit()
    return [S.product(p) for p in sorted(out, key=lambda x: x.score or 0, reverse=True)]


class SearchIn(BaseModel):
    keywords: str
    connector: str
    max_price: float | None = None
    category: str | None = None
    target_channel: str = "vinted"
    active: bool = True


def _search_dict(s: SearchQuery) -> dict:
    return {"id": s.id, "keywords": s.keywords, "connector": s.connector, "max_price": s.max_price,
            "category": s.category, "target_channel": s.target_channel, "active": s.active,
            "last_run_at": S._dt(s.last_run_at), "last_result_count": s.last_result_count}


@router.get("/searches")
def list_searches(db: Session = Depends(get_db)):
    return [_search_dict(s) for s in db.query(SearchQuery).order_by(SearchQuery.id)]


@router.post("/searches")
def create_search(body: SearchIn, db: Session = Depends(get_db)):
    if not registry.get(body.connector):
        raise HTTPException(400, "unknown connector")
    s = SearchQuery(**body.model_dump())
    db.add(s)
    db.commit()
    return _search_dict(s)


@router.patch("/searches/{sid}")
def toggle_search(sid: int, body: dict, db: Session = Depends(get_db)):
    s = _get(db, SearchQuery, sid)
    if "active" in body:
        s.active = bool(body["active"])
    db.commit()
    return _search_dict(s)


@router.delete("/searches/{sid}")
def delete_search(sid: int, db: Session = Depends(get_db)):
    db.delete(_get(db, SearchQuery, sid))
    db.commit()
    return {"ok": True}


# --------------------------------------------------------------- suppliers
class SupplierIn(BaseModel):
    name: str
    platform: str
    url: str | None = None
    rating: float | None = Field(None, ge=0, le=5)
    rating_count: int | None = None
    avg_ship_days: float | None = None
    return_policy: str | None = None
    is_wholesale: bool = False
    dropship_agreement: bool = False
    notes: str | None = None


@router.get("/suppliers")
def list_suppliers(db: Session = Depends(get_db)):
    return [S.supplier(s) | {"product_count": len(s.products)}
            for s in db.query(Supplier).order_by(Supplier.reliability.desc())]


@router.get("/suppliers/{sid}")
def get_supplier(sid: int, db: Session = Depends(get_db)):
    s = _get(db, Supplier, sid)
    d = S.supplier(s, full=True)
    d["price_history"] = [{"product_id": p.id, "title": p.title,
                           "history": [{"price": h.price, "at": S._dt(h.observed_at), "available": h.available}
                                       for h in p.price_history]} for p in s.products]
    return d


@router.post("/suppliers")
def create_supplier(body: SupplierIn, db: Session = Depends(get_db)):
    from ..core.scoring import supplier_reliability
    s = Supplier(**body.model_dump())
    s.reliability = supplier_reliability(s.rating, s.rating_count, 0, 0)
    db.add(s)
    db.commit()
    return S.supplier(s)


@router.patch("/suppliers/{sid}")
def patch_supplier(sid: int, body: SupplierIn, db: Session = Depends(get_db)):
    from ..core.scoring import supplier_reliability
    s = _get(db, Supplier, sid)
    for k, v in body.model_dump(exclude_unset=True).items():
        setattr(s, k, v)
    s.reliability = supplier_reliability(s.rating, s.rating_count, s.orders_ok or 0, s.orders_failed or 0)
    db.commit()
    return S.supplier(s)


# ---------------------------------------------------------------- listings
class ListingPatch(BaseModel):
    title: str | None = Field(None, max_length=200)
    description: str | None = None
    category: str | None = None
    price: float | None = Field(None, gt=0)
    keywords: list[str] | None = None


class PublishIn(BaseModel):
    external_url: str | None = None


@router.get("/listings")
def list_listings(status: str | None = None, db: Session = Depends(get_db)):
    q = db.query(Listing)
    if status:
        q = q.filter(Listing.status.in_(status.split(",")))
    return [S.listing(l) for l in q.order_by(Listing.updated_at.desc())]


@router.get("/listings/{lid}")
def get_listing(lid: int, db: Session = Depends(get_db)):
    return S.listing(_get(db, Listing, lid), with_export=True)


@router.patch("/listings/{lid}")
def patch_listing(lid: int, body: ListingPatch, db: Session = Depends(get_db)):
    lst = _get(db, Listing, lid)
    _op(operations.update_listing, db, lst, body.model_dump(exclude_unset=True))
    db.commit()
    return S.listing(lst, with_export=True)


@router.post("/listings/{lid}/publish")
def publish_listing(lid: int, body: PublishIn, db: Session = Depends(get_db)):
    lst = _get(db, Listing, lid)
    _op(operations.mark_published, db, lst, body.external_url)
    db.commit()
    return S.listing(lst, with_export=True)


@router.post("/listings/{lid}/pause")
def pause(lid: int, body: ReasonIn, db: Session = Depends(get_db)):
    lst = _get(db, Listing, lid)
    operations.pause_listing(db, lst, body.reason, "operator")
    db.commit()
    return S.listing(lst)


@router.post("/listings/{lid}/resume")
def resume(lid: int, db: Session = Depends(get_db)):
    lst = _get(db, Listing, lid)
    if lst.status != "paused":
        raise HTTPException(400, "listing not paused")
    lst = _op(operations.build_listing, db, lst.product, lst.strategy, lst.channel)
    db.commit()
    return S.listing(lst)


@router.post("/listings/{lid}/withdraw")
def withdraw(lid: int, db: Session = Depends(get_db)):
    lst = _get(db, Listing, lid)
    if lst.status == "sold":
        raise HTTPException(400, "listing sold")
    lst.status = "withdrawn"
    if lst.product.status == "listed":
        lst.product.status = "purchased" if lst.product.owned else "analyzed"
    db.commit()
    return S.listing(lst)


# ------------------------------------------------------------------ orders
class OrderIn(BaseModel):
    listing_id: int
    sale_price: float = Field(gt=0)
    buyer_ref: str | None = None
    delivery_info: str | None = None


class TransitionIn(BaseModel):
    target: str
    note: str | None = None
    tracking_number: str | None = None
    carrier: str | None = None


@router.get("/orders")
def list_orders(status: str | None = None, db: Session = Depends(get_db)):
    q = db.query(Order)
    if status:
        q = q.filter(Order.status.in_(status.split(",")))
    return [S.order(o) for o in q.order_by(Order.created_at.desc())]


@router.get("/orders/{oid}")
def get_order(oid: int, db: Session = Depends(get_db)):
    o = _get(db, Order, oid)
    d = S.order(o, full=True)
    d["purchase_requests"] = [S.purchase(pr) for pr in db.query(PurchaseRequest).filter(PurchaseRequest.order_id == oid)]
    return d


@router.post("/orders")
def create_order(body: OrderIn, db: Session = Depends(get_db)):
    lst = _get(db, Listing, body.listing_id)
    o = _op(operations.create_order, db, lst, body.sale_price, body.buyer_ref, body.delivery_info)
    db.commit()
    return S.order(o, full=True)


@router.post("/orders/{oid}/transition")
def transition(oid: int, body: TransitionIn, db: Session = Depends(get_db)):
    o = _get(db, Order, oid)
    _op(operations.transition_order, db, o, body.target, note=body.note, tracking_number=body.tracking_number,
        carrier=body.carrier)
    db.commit()
    return S.order(o, full=True)


@router.get("/pipeline")
def pipeline(db: Session = Depends(get_db)):
    pc = dict(db.query(Product.status, func.count(Product.id)).group_by(Product.status).all())
    lc = dict(db.query(Listing.status, func.count(Listing.id)).group_by(Listing.status).all())
    oc = dict(db.query(Order.status, func.count(Order.id)).group_by(Order.status).all())
    counts = {
        "identified": pc.get("identified", 0) + pc.get("rejected", 0),
        "analyzed": pc.get("analyzed", 0) + pc.get("approved", 0) + pc.get("purchased", 0) - lc.get("ready", 0) - lc.get("needs_input", 0),
        "listing_prepared": lc.get("ready", 0) + lc.get("needs_input", 0) + lc.get("draft", 0),
        "listing_published": lc.get("published", 0),
    }
    counts["analyzed"] = max(0, counts["analyzed"])
    return [{"key": k, "label": l, "scope": s, "count": counts.get(k, oc.get(k, 0))} for k, l, s in PIPELINE]


# --------------------------------------------------------------- purchases
class ExecuteIn(BaseModel):
    executed_amount: float = Field(gt=0)


@router.get("/purchases")
def list_purchases(status: str | None = None, db: Session = Depends(get_db)):
    q = db.query(PurchaseRequest)
    if status:
        q = q.filter(PurchaseRequest.status.in_(status.split(",")))
    return [S.purchase(p) for p in q.order_by(PurchaseRequest.created_at.desc())]


@router.post("/purchases/{prid}/approve")
def approve_purchase(prid: int, db: Session = Depends(get_db)):
    pr = _get(db, PurchaseRequest, prid)
    _op(operations.decide_purchase, db, pr, True)
    db.commit()
    return S.purchase(pr)


@router.post("/purchases/{prid}/reject")
def reject_purchase(prid: int, body: ReasonIn, db: Session = Depends(get_db)):
    pr = _get(db, PurchaseRequest, prid)
    _op(operations.decide_purchase, db, pr, False, note=body.reason)
    db.commit()
    return S.purchase(pr)


@router.post("/purchases/{prid}/execute")
def execute_purchase(prid: int, body: ExecuteIn, db: Session = Depends(get_db)):
    pr = _get(db, PurchaseRequest, prid)
    _op(operations.execute_purchase, db, pr, body.executed_amount)
    db.commit()
    return S.purchase(pr)


@router.post("/purchases/{prid}/fail")
def fail_purchase(prid: int, body: ReasonIn, db: Session = Depends(get_db)):
    pr = _get(db, PurchaseRequest, prid)
    _op(operations.fail_purchase, db, pr, body.reason)
    db.commit()
    return S.purchase(pr)


# ----------------------------------------------------------------- finance
class LedgerIn(BaseModel):
    kind: Literal["capital_in", "withdrawal", "adjustment", "fee", "shipping"]
    amount: float
    note: str | None = None


def _ledger_dict(e: LedgerEntry) -> dict:
    return {"id": e.id, "kind": e.kind, "amount": e.amount, "order_id": e.order_id, "product_id": e.product_id,
            "note": e.note, "is_demo": e.is_demo, "at": S._dt(e.at)}


@router.get("/finance")
def finance(db: Session = Depends(get_db)):
    cap = capital_service.summary(db)
    by_kind = dict(db.query(LedgerEntry.kind, func.sum(LedgerEntry.amount)).group_by(LedgerEntry.kind).all())
    delivered = db.query(Order).filter(Order.status.in_(("delivered", "after_sales"))).all()
    revenue = sum(o.sale_price for o in delivered)
    cogs = sum(o.acquisition_cost for o in delivered)
    fees = sum(o.fees + o.outbound_shipping_cost for o in delivered)
    gross = revenue - cogs - fees
    refunds = -(by_kind.get("refund") or 0)
    injected = (by_kind.get("capital_in") or 0) + (by_kind.get("withdrawal") or 0)
    by_channel: dict[str, dict] = {}
    by_cat: dict[str, dict] = {}
    for o in delivered:
        for key, bucket in ((o.channel, by_channel), (o.product.category, by_cat)):
            b = bucket.setdefault(key, {"orders": 0, "revenue": 0.0, "profit": 0.0})
            b["orders"] += 1
            b["revenue"] = round(b["revenue"] + o.sale_price, 2)
            b["profit"] = round(b["profit"] + o.margin, 2)
    realised = gross - refunds
    plan = capital_core.reinvestment_plan(realised, float(settings_store.get(db, "capital.reinvest_ratio")))
    ledger = db.query(LedgerEntry).order_by(LedgerEntry.at.desc()).limit(200).all()
    snaps = db.query(FinanceSnapshot).order_by(FinanceSnapshot.day).all()
    roi = realised / injected if injected else None
    return {
        "capital": cap, "capital_injected": round(injected, 2),
        "pnl": {"revenue": round(revenue, 2), "cogs": round(cogs, 2), "fees_shipping": round(fees, 2),
                "refunds": round(refunds, 2), "gross_profit": round(gross, 2), "net_profit": round(realised, 2),
                "roi_on_capital": round(roi, 4) if roi is not None else None, "orders_delivered": len(delivered)},
        "by_channel": by_channel, "by_category": by_cat, "by_kind": {k: round(v or 0, 2) for k, v in by_kind.items()},
        "reinvestment": plan,
        "ledger": [_ledger_dict(e) for e in ledger],
        "snapshots": [{"day": s.day, "equity": s.equity, "cash": s.cash, "committed": s.committed,
                       "inventory": s.inventory_at_cost, "profit": s.profit_cum} for s in snaps],
    }


@router.post("/finance/ledger")
def add_ledger(body: LedgerIn, db: Session = Depends(get_db)):
    amount = body.amount
    if body.kind == "capital_in":
        amount = abs(amount)
    elif body.kind in ("withdrawal", "fee", "shipping"):
        amount = -abs(amount)
        if body.kind == "withdrawal" and abs(amount) > capital_service.summary(db)["available"] + 1e-9:
            raise HTTPException(400, "withdrawal exceeds available capital")
    e = LedgerEntry(kind=body.kind, amount=round(amount, 2), note=body.note)
    db.add(e)
    activity.log(db, "operator", f"Ledger {body.kind} EUR {amount:.2f}")
    db.commit()
    return _ledger_dict(e)


@router.get("/finance/report.csv", response_class=PlainTextResponse)
def finance_csv(db: Session = Depends(get_db)):
    buf = io.StringIO()
    w = csv.writer(buf)
    w.writerow(["order", "channel", "product", "category", "status", "sale_price", "acquisition_cost", "fees",
                "shipping", "margin", "created_at", "delivered_at", "demo"])
    for o in db.query(Order).order_by(Order.created_at):
        w.writerow([o.code, o.channel, o.product.title, o.product.category, o.status, o.sale_price,
                    o.acquisition_cost, o.fees, o.outbound_shipping_cost, o.margin, o.created_at, o.delivered_at,
                    o.is_demo])
    return PlainTextResponse(buf.getvalue(), media_type="text/csv",
                             headers={"Content-Disposition": "attachment; filename=orders_report.csv"})


# -------------------------------------------------------------- automation
@router.get("/automation")
def automation(db: Session = Depends(get_db)):
    agents = []
    for key in PIPELINE_ORDER:
        a = ALL[key]
        last = db.query(AgentRun).filter(AgentRun.agent == key).order_by(AgentRun.started_at.desc()).first()
        errors24 = db.query(AgentRun).filter(AgentRun.agent == key, AgentRun.status == "error",
                                             AgentRun.started_at > utcnow() - timedelta(hours=24)).count()
        agents.append({"key": key, "label": a.label, "role": a.role, "errors_24h": errors24,
                       "last_run": {"status": last.status, "summary": last.summary, "trigger": last.trigger,
                                    "started_at": S._dt(last.started_at), "finished_at": S._dt(last.finished_at),
                                    "error": last.error} if last else None})
    runs = db.query(AgentRun).order_by(AgentRun.started_at.desc()).limit(50).all()
    pending = {
        "purchase_approvals": db.query(PurchaseRequest).filter(PurchaseRequest.status == "pending_approval").count(),
        "purchases_to_execute": db.query(PurchaseRequest).filter(PurchaseRequest.status == "approved").count(),
        "listings_need_input": db.query(Listing).filter(Listing.status == "needs_input").count(),
        "listings_ready_to_publish": db.query(Listing).filter(Listing.status == "ready").count(),
        "items_to_receive": db.query(Product).filter(Product.status == "purchased", Product.owned.is_(False),
                                                     Product.fulfilment_mode == "buy_first").count(),
        "orders_to_ship": db.query(Order).filter(Order.status.in_(("order_received", "source_purchase_confirmed"))).count(),
    }
    return {
        "agents": agents, "jobs": scheduler.jobs(),
        "runs": [{"id": r.id, "agent": r.agent, "trigger": r.trigger, "status": r.status, "summary": r.summary,
                  "error": r.error, "started_at": S._dt(r.started_at), "finished_at": S._dt(r.finished_at)} for r in runs],
        "pending": pending,
        "connectors": [c.status() for c in registry.all_connectors().values()],
        "notifications_enabled": notify.enabled(),
    }


@router.post("/agents/{key}/run")
def run_agent(key: str):
    if key not in ALL:
        raise HTTPException(404, "unknown agent")
    r = execute(ALL[key], "manual")
    return {"agent": key, "status": r.status, "summary": r.summary, "error": r.error}


@router.post("/automation/pipeline")
def run_pipeline():
    runs = scheduler.run_pipeline("manual")
    return [{"agent": r.agent, "status": r.status, "summary": r.summary} for r in runs]


@router.get("/logs")
def logs(level: str | None = None, source: str | None = None, limit: int = Query(200, le=1000),
         db: Session = Depends(get_db)):
    q = db.query(LogEntry)
    if level:
        q = q.filter(LogEntry.level.in_(level.split(",")))
    if source:
        q = q.filter(LogEntry.source == source)
    return [{"id": l.id, "level": l.level, "source": l.source, "message": l.message, "context": l.context,
             "at": S._dt(l.at)} for l in q.order_by(LogEntry.at.desc()).limit(limit)]


@router.get("/alerts")
def alerts(status: str = "open", db: Session = Depends(get_db)):
    q = db.query(Alert)
    if status != "all":
        q = q.filter(Alert.status.in_(status.split(",")))
    return [S.alert(a) for a in q.order_by(Alert.created_at.desc()).limit(300)]


@router.post("/alerts/{aid}/{action}")
def alert_action(aid: int, action: Literal["acknowledge", "resolve"], db: Session = Depends(get_db)):
    a = _get(db, Alert, aid)
    a.status = "acknowledged" if action == "acknowledge" else "resolved"
    if action == "resolve":
        a.resolved_at = utcnow()
    db.commit()
    return S.alert(a)


# ---------------------------------------------------------------- settings
@router.get("/settings")
def get_settings_(db: Session = Depends(get_db)):
    return settings_store.all_settings(db)


@router.put("/settings")
def put_settings(body: dict, db: Session = Depends(get_db)):
    return _op(settings_store.set_many, db, body)
