"""The eight specialised agents. They share the database and communicate only
through it (statuses, alerts, purchase requests), which keeps them decoupled
and individually testable."""
from __future__ import annotations

from datetime import timedelta

from sqlalchemy import func
from sqlalchemy.orm import Session

from ..connectors import registry
from ..connectors.base import ConnectorError
from ..core import capital as capital_core
from ..models import (
    FinanceSnapshot, LedgerEntry, Listing, MarketComparable, Order, Product, PurchaseRequest, SearchQuery, utcnow,
)
from ..services import activity, analysis, capital_service, operations, products, settings_store
from .base import Agent

ACTIVE_SOURCE_STATUSES = ("analyzed", "approved", "listed", "ordered")


class MarketScout(Agent):
    key, label = "market_scout", "Market Scout"
    role = "Runs saved searches on enabled connectors and ingests new offers."

    def run(self, db):
        created = seen = 0
        errors = []
        for q in db.query(SearchQuery).filter(SearchQuery.active.is_(True)).all():
            conn = registry.get(q.connector)
            if not conn or not conn.enabled() or not conn.can_search:
                errors.append(f"query #{q.id}: connector '{q.connector}' unavailable")
                continue
            try:
                offers = conn.search(q.keywords, max_price=q.max_price, category=q.category)
            except ConnectorError as e:
                errors.append(f"query #{q.id}: {e}")
                activity.raise_alert(db, severity="warning", kind="connector_error", source=self.key,
                                     entity_type="search_query", entity_id=q.id, message=str(e))
                continue
            for o in offers:
                _, new = products.ingest_offer(db, conn.key, conn.platform, o, target_channel=q.target_channel,
                                               is_demo=conn.kind == "demo")
                created += int(new)
                seen += 1
            q.last_run_at, q.last_result_count = utcnow(), len(offers)
        db.flush()
        return f"{seen} offers seen, {created} new", {"seen": seen, "created": created, "errors": errors}


class DemandAnalyst(Agent):
    key, label = "demand_analyst", "Demand Analyst"
    role = "Collects market comparables (demand, competition, resale price evidence)."
    STALE = timedelta(hours=72)

    def _comparable_connector(self, p: Product):
        src = registry.get(p.connector)
        if src and src.enabled() and src.can_comparables:
            return src
        ebay = registry.get("ebay")
        if ebay and ebay.enabled():
            return ebay  # cross-market proxy: eBay asking prices
        return None

    def run(self, db):
        updated, skipped = 0, 0
        cutoff = utcnow() - self.STALE
        cands = db.query(Product).filter(Product.status.in_(("identified", "analyzed", "rejected"))).all()
        for p in cands:
            last = max((c.observed_at for c in p.comparables if c.source != "manual"), default=None)
            if last and last > cutoff:
                continue
            conn = self._comparable_connector(p)
            if not conn:
                skipped += 1
                continue
            key = p.title if conn.kind != "demo" else p.title
            try:
                comps = conn.comparables(key)
            except ConnectorError as e:
                activity.log(db, self.key, f"comparables failed for #{p.id}: {e}", level="warning")
                continue
            products.add_comparables(db, p, comps, channel=p.target_channel if conn.kind == "demo" else conn.platform,
                                     source=conn.key)
            updated += 1
        db.flush()
        return (f"comparables refreshed for {updated} products; {skipped} need manual comparables",
                {"updated": updated, "manual_needed": skipped})


class PriceAnalyst(Agent):
    key, label = "price_analyst", "Price Analyst"
    role = "Prices, scores and gates products (margin, ROI, capital, policy)."

    def run(self, db):
        n = viable = 0
        auto = bool(settings_store.get(db, "scoring.auto_approve"))
        thr = float(settings_store.get(db, "scoring.approve_threshold"))
        stale = utcnow() - timedelta(hours=12)
        for p in db.query(Product).filter(Product.status.in_(("identified", "analyzed", "rejected"))).all():
            if p.status != "identified" and p.analyzed_at and p.analyzed_at > stale:
                continue
            analysis.analyze(db, p)
            n += 1
            if p.status == "analyzed":
                viable += 1
                if auto and (p.score or 0) >= thr and p.data_confidence != "low":
                    # Auto-approval only creates a purchase REQUEST; spending still needs a human.
                    operations.approve_product(db, p, actor=self.key)
        db.flush()
        return f"{n} analysed, {viable} viable", {"analysed": n, "viable": viable}


class ListingBuilder(Agent):
    key, label = "listing_builder", "Listing Builder"
    role = "Prepares compliant listing drafts for purchased (or dropship-approved) products."

    def run(self, db):
        built = 0
        q = db.query(Product).filter(
            (Product.status == "purchased") | ((Product.status == "approved") & (Product.fulfilment_mode == "dropship")))
        for p in q.all():
            existing = [l for l in p.listings if l.status in ("ready", "published", "needs_input", "draft", "paused")]
            if existing and all(l.status != "needs_input" for l in existing):
                continue
            # (Re)build drafts; needs_input listings are rebuilt in case the operator added data.
            try:
                operations.build_listing(db, p)
                built += 1
            except operations.OperationError as e:
                activity.log(db, self.key, f"listing for #{p.id} skipped: {e}", level="warning")
        db.flush()
        return f"{built} listing drafts prepared", {"built": built}


class InventoryMonitor(Agent):
    key, label = "inventory_monitor", "Inventory Monitor"
    role = "Re-checks source price/availability; blocks sales/purchases when margin breaks."

    def run(self, db):
        checked = changed = blocked = stale = 0
        stale_h = float(settings_store.get(db, "monitor.stale_after_hours"))
        for p in db.query(Product).filter(Product.status.in_(ACTIVE_SOURCE_STATUSES + ("blocked",))).all():
            if p.owned:
                continue  # source price no longer matters once the item is ours
            conn = registry.get(p.connector)
            fresh = None
            if conn and conn.enabled() and conn.can_refresh and p.external_id:
                try:
                    fresh = conn.refresh(p.external_id)
                except ConnectorError as e:
                    activity.log(db, self.key, f"refresh failed #{p.id}: {e}", level="warning")
            if fresh is None:
                age = (utcnow() - p.last_checked_at).total_seconds() / 3600 if p.last_checked_at else 1e9
                if age > stale_h and p.status in ("approved", "listed", "ordered"):
                    stale += 1
                    activity.raise_alert(db, severity="warning", kind="stale_source", source=self.key,
                                         entity_type="product", entity_id=p.id,
                                         message=f"#{p.id} '{p.title[:50]}': source not re-checked for {age:.0f}h — verify price manually")
                continue
            checked += 1
            old_price, was_status = p.price, p.status
            if products.record_price(db, p, fresh.price or p.price, fresh.inbound_shipping, fresh.available, "connector"):
                changed += 1
                activity.resolve_alerts(db, "stale_source", "product", p.id)
                analysis.analyze(db, p)
                if p.gate_failures:
                    blocked += self._block(db, p, old_price, was_status)
                elif was_status == "blocked":
                    activity.resolve_alerts(db, "margin_broken", "product", p.id)
        db.flush()
        return (f"{checked} refreshed, {changed} changed, {blocked} blocked, {stale} stale",
                {"checked": checked, "changed": changed, "blocked": blocked, "stale": stale})

    def _block(self, db, p: Product, old_price: float, was_status: str) -> int:
        if was_status in ("analyzed",):
            return 0
        if p.status != "blocked":
            p.status = "blocked"
        for lst in p.listings:
            operations.pause_listing(db, lst, "source price/availability changed: margin no longer acceptable", self.key)
        reasons = "; ".join(p.gate_failures)
        sev = "critical"
        activity.raise_alert(db, severity=sev, kind="margin_broken", source=self.key, entity_type="product",
                             entity_id=p.id,
                             message=f"#{p.id} '{p.title[:50]}' BLOCKED (price EUR {old_price:.2f} -> {p.price:.2f}, "
                                     f"available={p.available}): {reasons}. New sales/purchases stopped.")
        for o in db.query(Order).filter(Order.product_id == p.id,
                                        Order.status.in_(("order_received", "source_purchase_pending"))):
            activity.raise_alert(db, severity="critical", kind="source_purchase_at_risk", source=self.key,
                                 entity_type="order", entity_id=o.id,
                                 message=f"{o.code}: source {'unavailable' if not p.available else 'price rose'} — "
                                         f"purchase at risk. Decide: buy at new price or cancel/refund.")
        return 1


class OrderManagerAgent(Agent):
    key, label = "order_manager", "Order Manager"
    role = "Watches order SLAs: pending purchases, shipping deadlines, tracking."

    def run(self, db):
        now = utcnow()
        sla = timedelta(hours=float(settings_store.get(db, "orders.purchase_sla_hours")))
        track_stale = timedelta(days=float(settings_store.get(db, "orders.tracking_stale_days")))
        n = 0
        for o in db.query(Order).filter(Order.status.notin_(("delivered", "after_sales", "cancelled", "returned"))):
            last_change = o.events[-1].at if o.events else o.created_at
            if o.status == "source_purchase_pending" and now - last_change > sla:
                n += 1
                activity.raise_alert(db, severity="critical", kind="order_delay", source=self.key, entity_type="order",
                                     entity_id=o.id, message=f"{o.code}: source purchase pending > {sla.total_seconds()/3600:.0f}h — risk of late shipment")
            if o.status in ("order_received", "source_purchase_confirmed", "shipping") and o.ship_by and now > o.ship_by:
                n += 1
                activity.raise_alert(db, severity="critical", kind="order_delay", source=self.key, entity_type="order",
                                     entity_id=o.id, message=f"{o.code}: ship-by date passed ({o.ship_by:%Y-%m-%d})")
            elif o.status in ("order_received", "source_purchase_confirmed") and o.ship_by and o.ship_by - now < timedelta(hours=24):
                n += 1
                activity.raise_alert(db, severity="warning", kind="ship_soon", source=self.key, entity_type="order",
                                     entity_id=o.id, message=f"{o.code}: ship within 24h")
            if o.status == "shipping" and not o.tracking_number and now - last_change > timedelta(hours=24):
                n += 1
                activity.raise_alert(db, severity="warning", kind="missing_tracking", source=self.key,
                                     entity_type="order", entity_id=o.id, message=f"{o.code}: shipped >24h without tracking number")
            if o.status == "in_transit" and now - last_change > track_stale:
                n += 1
                activity.raise_alert(db, severity="warning", kind="tracking_stale", source=self.key,
                                     entity_type="order", entity_id=o.id,
                                     message=f"{o.code}: in transit for > {track_stale.days} days — check carrier")
        # Approved dropship purchases waiting for the operator to pay
        for pr in db.query(PurchaseRequest).filter(PurchaseRequest.status == "approved",
                                                   PurchaseRequest.order_id.isnot(None)):
            activity.raise_alert(db, severity="warning", kind="purchase_to_execute", source=self.key,
                                 entity_type="purchase_request", entity_id=pr.id,
                                 message=f"Purchase #{pr.id} approved — buy it on the source platform and mark executed")
        db.flush()
        return f"{n} order issues flagged", {"issues": n}


class FinanceAgent(Agent):
    key, label = "finance", "Finance Agent"
    role = "Tracks cash, commitments, revenue, profit and reinvestment."

    def run(self, db):
        cap = capital_service.summary(db)
        rev = db.query(func.coalesce(func.sum(LedgerEntry.amount), 0.0)).filter(LedgerEntry.kind == "sale").scalar()
        injected = db.query(func.coalesce(func.sum(LedgerEntry.amount), 0.0)).filter(
            LedgerEntry.kind.in_(("capital_in", "withdrawal"))).scalar()
        profit = round(cap["equity"] - injected, 2)  # equity growth over net injected capital
        day = utcnow().strftime("%Y-%m-%d")
        snap = db.query(FinanceSnapshot).filter(FinanceSnapshot.day == day).first() or FinanceSnapshot(day=day)
        snap.cash, snap.committed, snap.inventory_at_cost = cap["cash"], cap["committed"], cap["inventory_at_cost"]
        snap.equity, snap.revenue_cum, snap.profit_cum, snap.at = cap["equity"], rev, profit, utcnow()
        db.add(snap)
        if injected > 0 and cap["equity"] < injected * 0.8:
            activity.raise_alert(db, severity="critical", kind="drawdown", source=self.key, entity_type="finance",
                                 entity_id=None, message=f"Equity EUR {cap['equity']:.2f} is >20% below invested EUR {injected:.2f}")
        if cap["available"] < 5 and cap["open_positions"] == 0:
            activity.raise_alert(db, severity="warning", kind="low_capital", source=self.key, entity_type="finance",
                                 entity_id=None, message="Available capital below EUR 5 with no open positions")
        plan = capital_core.reinvestment_plan(profit, float(settings_store.get(db, "capital.reinvest_ratio")))
        db.flush()
        return (f"equity EUR {cap['equity']:.2f}, profit EUR {profit:.2f}",
                {"capital": cap, "revenue": rev, "profit": profit, "reinvestment": plan})


class RiskManager(Agent):
    key, label = "risk_manager", "Risk Manager"
    role = "Detects policy, fraud, margin, concentration and cancellation risks."

    def run(self, db):
        issues = 0
        alert = lambda **kw: activity.raise_alert(db, source=self.key, **kw)  # noqa: E731

        # 1. Policy: dropship listings on channels that forbid it
        for p in db.query(Product).filter(Product.fulfilment_mode == "dropship",
                                          Product.status.in_(("approved", "listed", "ordered"))):
            from ..services import catalog
            v = analysis.policy_violations(p, catalog.channel(p.target_channel))
            if v:
                issues += 1
                alert(severity="critical", kind="policy_violation", entity_type="product", entity_id=p.id,
                      message=f"#{p.id}: {'; '.join(v)}")
                for lst in p.listings:
                    operations.pause_listing(db, lst, "platform policy violation", self.key)

        # 2. Listings priced below minimum acceptable price
        for lst in db.query(Listing).filter(Listing.status.in_(("ready", "published"))):
            if lst.product.min_price and lst.price < lst.product.min_price - 0.01:
                issues += 1
                alert(severity="critical", kind="price_below_min", entity_type="listing", entity_id=lst.id,
                      message=f"Listing #{lst.id} price EUR {lst.price:.2f} < minimum EUR {lst.product.min_price:.2f}")

        # 3. Negative-margin orders
        for o in db.query(Order).filter(Order.margin < 0, Order.status.notin_(("cancelled", "returned"))):
            issues += 1
            alert(severity="critical", kind="negative_margin", entity_type="order", entity_id=o.id,
                  message=f"{o.code} margin EUR {o.margin:.2f}")

        # 4. Category concentration of capital at risk
        held = db.query(Product).filter(Product.status.in_(("purchased", "listed", "ordered", "approved"))).all()
        total = sum((p.actual_cost or p.price) for p in held)
        if total > 0 and len(held) >= 2:
            by_cat: dict[str, float] = {}
            for p in held:
                by_cat[p.category] = by_cat.get(p.category, 0) + (p.actual_cost or p.price)
            lim = float(settings_store.get(db, "risk.max_category_concentration"))
            for cat, v in by_cat.items():
                if v / total > lim:
                    issues += 1
                    alert(severity="warning", kind="concentration", entity_type="category", entity_id=None,
                          message=f"{v/total:.0%} of committed capital in '{cat}' (limit {lim:.0%})")

        # 5. Cancellation / return rate
        orders = db.query(Order).count()
        bad = db.query(Order).filter(Order.status.in_(("cancelled", "returned"))).count()
        lim = float(settings_store.get(db, "risk.max_cancel_rate"))
        if orders >= 5 and bad / orders > lim:
            issues += 1
            alert(severity="critical", kind="cancel_rate", entity_type="finance", entity_id=None,
                  message=f"Cancellation/return rate {bad/orders:.0%} exceeds {lim:.0%} — account health at risk")

        # 6. Unreliable suppliers on active deals; suspicious prices (possible scam/counterfeit)
        min_rel = float(settings_store.get(db, "risk.min_supplier_reliability"))
        for p in db.query(Product).filter(Product.status.in_(("analyzed", "approved"))):
            if p.supplier and p.supplier.reliability < min_rel:
                issues += 1
                alert(severity="warning", kind="unreliable_supplier", entity_type="product", entity_id=p.id,
                      message=f"#{p.id} supplier '{p.supplier.name}' reliability {p.supplier.reliability:.0%}")
            ref = (p.pricing or {}).get("market_reference", {})
            if ref.get("median") and p.price < 0.25 * ref["median"]:
                issues += 1
                alert(severity="warning", kind="suspicious_price", entity_type="product", entity_id=p.id,
                      message=f"#{p.id} costs <25% of market median — check for counterfeit/scam before buying")

        # 7. Pending approvals waiting too long
        old = utcnow() - timedelta(hours=48)
        for pr in db.query(PurchaseRequest).filter(PurchaseRequest.status == "pending_approval",
                                                   PurchaseRequest.created_at < old):
            issues += 1
            alert(severity="warning", kind="approval_stale", entity_type="purchase_request", entity_id=pr.id,
                  message=f"Purchase request #{pr.id} waiting for approval > 48h (the offer may be gone)")
        db.flush()
        return f"{issues} risk findings", {"findings": issues}


ALL: dict[str, Agent] = {a.key: a for a in [
    MarketScout(), DemandAnalyst(), PriceAnalyst(), ListingBuilder(),
    InventoryMonitor(), OrderManagerAgent(), FinanceAgent(), RiskManager(),
]}
PIPELINE_ORDER = ["market_scout", "demand_analyst", "price_analyst", "listing_builder",
                  "inventory_monitor", "order_manager", "risk_manager", "finance"]
_ = MarketComparable  # keep import for type reference
