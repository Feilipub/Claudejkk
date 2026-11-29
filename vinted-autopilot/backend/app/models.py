"""SQLAlchemy models — the shared database all agents operate on."""
from __future__ import annotations

from datetime import datetime, timezone

from sqlalchemy import (
    JSON,
    Boolean,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .db import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc).replace(tzinfo=None)


class Setting(Base):
    """Runtime-tunable business parameter (JSON value)."""
    __tablename__ = "settings"
    key: Mapped[str] = mapped_column(String(80), primary_key=True)
    value: Mapped[dict | list | float | int | str | bool | None] = mapped_column(JSON)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)


class Supplier(Base):
    """A source seller / supplier (marketplace seller, wholesaler, shop)."""
    __tablename__ = "suppliers"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    name: Mapped[str] = mapped_column(String(200))
    platform: Mapped[str] = mapped_column(String(50))  # vinted, ebay, subito, wholesale...
    url: Mapped[str | None] = mapped_column(String(500))
    rating: Mapped[float | None] = mapped_column(Float)  # 0-5 as shown on platform
    rating_count: Mapped[int | None] = mapped_column(Integer)
    reliability: Mapped[float] = mapped_column(Float, default=0.5)  # 0-1, computed
    avg_ship_days: Mapped[float | None] = mapped_column(Float)
    return_policy: Mapped[str | None] = mapped_column(String(300))
    # True only for wholesale suppliers with a dropship agreement.
    is_wholesale: Mapped[bool] = mapped_column(Boolean, default=False)
    dropship_agreement: Mapped[bool] = mapped_column(Boolean, default=False)
    orders_ok: Mapped[int] = mapped_column(Integer, default=0)
    orders_failed: Mapped[int] = mapped_column(Integer, default=0)
    notes: Mapped[str | None] = mapped_column(Text)
    is_demo: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    products: Mapped[list[Product]] = relationship(back_populates="supplier")


class SearchQuery(Base):
    """Saved search executed by the Market Scout."""
    __tablename__ = "search_queries"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    keywords: Mapped[str] = mapped_column(String(200))
    connector: Mapped[str] = mapped_column(String(50))
    category: Mapped[str | None] = mapped_column(String(100))
    max_price: Mapped[float | None] = mapped_column(Float)
    target_channel: Mapped[str] = mapped_column(String(50), default="vinted")
    active: Mapped[bool] = mapped_column(Boolean, default=True)
    last_run_at: Mapped[datetime | None] = mapped_column(DateTime)
    last_result_count: Mapped[int | None] = mapped_column(Integer)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class Product(Base):
    """A sourcing opportunity: a concrete offer at a source + its analysis."""
    __tablename__ = "products"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    supplier_id: Mapped[int | None] = mapped_column(ForeignKey("suppliers.id"))
    connector: Mapped[str] = mapped_column(String(50))  # where the data came from
    external_id: Mapped[str | None] = mapped_column(String(120), index=True)
    source_url: Mapped[str | None] = mapped_column(String(800))
    title: Mapped[str] = mapped_column(String(300))
    brand: Mapped[str | None] = mapped_column(String(120))
    category: Mapped[str] = mapped_column(String(100), default="other")
    # Condition exactly as stated by the source. Never upgraded by the system.
    source_condition: Mapped[str | None] = mapped_column(String(60))
    # Condition verified by the operator (after receiving / inspecting).
    verified_condition: Mapped[str | None] = mapped_column(String(60))
    size: Mapped[str | None] = mapped_column(String(40))
    color: Mapped[str | None] = mapped_column(String(40))
    description: Mapped[str | None] = mapped_column(Text)
    attributes: Mapped[dict] = mapped_column(JSON, default=dict)
    image_url: Mapped[str | None] = mapped_column(String(800))
    # source_only: image belongs to the source listing, NOT reusable.
    # own: operator photos. licensed: supplier grants usage rights.
    image_rights: Mapped[str] = mapped_column(String(20), default="source_only")
    own_images: Mapped[list] = mapped_column(JSON, default=list)
    currency: Mapped[str] = mapped_column(String(3), default="EUR")
    price: Mapped[float] = mapped_column(Float)
    inbound_shipping: Mapped[float] = mapped_column(Float, default=0.0)
    available: Mapped[bool] = mapped_column(Boolean, default=True)
    stock_qty: Mapped[int | None] = mapped_column(Integer)
    last_checked_at: Mapped[datetime | None] = mapped_column(DateTime)

    # --- analysis -------------------------------------------------------
    target_channel: Mapped[str] = mapped_column(String(50), default="vinted")
    fulfilment_mode: Mapped[str] = mapped_column(String(20), default="buy_first")  # buy_first | dropship
    # identified -> analyzed -> approved | rejected | blocked -> purchased -> listed -> sold
    status: Mapped[str] = mapped_column(String(30), default="identified", index=True)
    owned: Mapped[bool] = mapped_column(Boolean, default=False)  # item physically in our hands
    actual_cost: Mapped[float | None] = mapped_column(Float)  # paid, incl. shipping
    score: Mapped[float | None] = mapped_column(Float)
    subscores: Mapped[dict] = mapped_column(JSON, default=dict)
    pricing: Mapped[dict] = mapped_column(JSON, default=dict)
    demand: Mapped[dict] = mapped_column(JSON, default=dict)
    risks: Mapped[list] = mapped_column(JSON, default=list)
    gate_failures: Mapped[list] = mapped_column(JSON, default=list)
    est_resale_price: Mapped[float | None] = mapped_column(Float)
    recommended_price: Mapped[float | None] = mapped_column(Float)
    min_price: Mapped[float | None] = mapped_column(Float)
    est_profit: Mapped[float | None] = mapped_column(Float)
    margin_pct: Mapped[float | None] = mapped_column(Float)
    data_confidence: Mapped[str] = mapped_column(String(10), default="low")  # low|medium|high
    analyzed_at: Mapped[datetime | None] = mapped_column(DateTime)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime)
    is_demo: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)

    supplier: Mapped[Supplier | None] = relationship(back_populates="products")
    comparables: Mapped[list[MarketComparable]] = relationship(
        back_populates="product", cascade="all, delete-orphan"
    )
    price_history: Mapped[list[PriceHistory]] = relationship(
        back_populates="product", cascade="all, delete-orphan", order_by="PriceHistory.observed_at"
    )
    listings: Mapped[list[Listing]] = relationship(back_populates="product")


class PriceHistory(Base):
    __tablename__ = "price_history"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    product_id: Mapped[int] = mapped_column(ForeignKey("products.id"), index=True)
    price: Mapped[float] = mapped_column(Float)
    inbound_shipping: Mapped[float] = mapped_column(Float, default=0.0)
    available: Mapped[bool] = mapped_column(Boolean, default=True)
    source: Mapped[str] = mapped_column(String(30), default="connector")  # connector|manual
    observed_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    product: Mapped[Product] = relationship(back_populates="price_history")


class MarketComparable(Base):
    """A comparable listing on the target market, used for resale price and demand."""
    __tablename__ = "market_comparables"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    product_id: Mapped[int] = mapped_column(ForeignKey("products.id"), index=True)
    channel: Mapped[str] = mapped_column(String(50))
    title: Mapped[str] = mapped_column(String(300))
    price: Mapped[float] = mapped_column(Float)
    sold: Mapped[bool] = mapped_column(Boolean, default=False)
    url: Mapped[str | None] = mapped_column(String(800))
    source: Mapped[str] = mapped_column(String(30), default="manual")
    observed_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    product: Mapped[Product] = relationship(back_populates="comparables")


class Listing(Base):
    __tablename__ = "listings"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    product_id: Mapped[int] = mapped_column(ForeignKey("products.id"), index=True)
    channel: Mapped[str] = mapped_column(String(50))
    title: Mapped[str] = mapped_column(String(200))
    description: Mapped[str] = mapped_column(Text)
    category: Mapped[str] = mapped_column(String(150))
    attributes: Mapped[dict] = mapped_column(JSON, default=dict)
    keywords: Mapped[list] = mapped_column(JSON, default=list)
    condition_text: Mapped[str | None] = mapped_column(String(100))
    price: Mapped[float] = mapped_column(Float)
    strategy: Mapped[str] = mapped_column(String(20), default="balanced")
    shipping_info: Mapped[str | None] = mapped_column(Text)
    images: Mapped[list] = mapped_column(JSON, default=list)
    # draft -> needs_input -> ready -> published -> paused | sold | withdrawn
    status: Mapped[str] = mapped_column(String(20), default="draft", index=True)
    compliance_issues: Mapped[list] = mapped_column(JSON, default=list)
    external_url: Mapped[str | None] = mapped_column(String(800))
    published_at: Mapped[datetime | None] = mapped_column(DateTime)
    paused_reason: Mapped[str | None] = mapped_column(String(300))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)
    product: Mapped[Product] = relationship(back_populates="listings")


class Order(Base):
    __tablename__ = "orders"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    code: Mapped[str] = mapped_column(String(20), unique=True)
    product_id: Mapped[int] = mapped_column(ForeignKey("products.id"))
    listing_id: Mapped[int | None] = mapped_column(ForeignKey("listings.id"))
    channel: Mapped[str] = mapped_column(String(50))
    buyer_ref: Mapped[str | None] = mapped_column(String(120))  # platform username / order ref
    sale_price: Mapped[float] = mapped_column(Float)
    shipping_charged: Mapped[float] = mapped_column(Float, default=0.0)
    acquisition_cost: Mapped[float] = mapped_column(Float)  # expected until purchase executed
    fees: Mapped[float] = mapped_column(Float, default=0.0)
    outbound_shipping_cost: Mapped[float] = mapped_column(Float, default=0.0)
    margin: Mapped[float] = mapped_column(Float, default=0.0)
    status: Mapped[str] = mapped_column(String(40), default="order_received", index=True)
    delivery_info: Mapped[str | None] = mapped_column(Text)
    carrier: Mapped[str | None] = mapped_column(String(60))
    tracking_number: Mapped[str | None] = mapped_column(String(120))
    ship_by: Mapped[datetime | None] = mapped_column(DateTime)
    delivered_at: Mapped[datetime | None] = mapped_column(DateTime)
    is_demo: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)
    product: Mapped[Product] = relationship()
    events: Mapped[list[OrderEvent]] = relationship(
        back_populates="order", cascade="all, delete-orphan", order_by="OrderEvent.at"
    )


class OrderEvent(Base):
    __tablename__ = "order_events"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    order_id: Mapped[int] = mapped_column(ForeignKey("orders.id"), index=True)
    from_status: Mapped[str | None] = mapped_column(String(40))
    to_status: Mapped[str] = mapped_column(String(40))
    note: Mapped[str | None] = mapped_column(Text)
    actor: Mapped[str] = mapped_column(String(40), default="operator")
    at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    order: Mapped[Order] = relationship(back_populates="events")


class PurchaseRequest(Base):
    """A request to spend capital. The system NEVER pays: a human approves,
    pays on the platform manually, then marks it executed with the real amount."""
    __tablename__ = "purchase_requests"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    product_id: Mapped[int] = mapped_column(ForeignKey("products.id"))
    order_id: Mapped[int | None] = mapped_column(ForeignKey("orders.id"))
    amount: Mapped[float] = mapped_column(Float)
    executed_amount: Mapped[float | None] = mapped_column(Float)
    # pending_approval -> approved -> executed | rejected | cancelled
    status: Mapped[str] = mapped_column(String(20), default="pending_approval", index=True)
    reason: Mapped[str | None] = mapped_column(Text)
    capital_check: Mapped[dict] = mapped_column(JSON, default=dict)
    created_by: Mapped[str] = mapped_column(String(40), default="system")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    decided_at: Mapped[datetime | None] = mapped_column(DateTime)
    executed_at: Mapped[datetime | None] = mapped_column(DateTime)
    product: Mapped[Product] = relationship()


class LedgerEntry(Base):
    """Cash ledger. Positive = money in, negative = money out."""
    __tablename__ = "ledger"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    kind: Mapped[str] = mapped_column(String(30))  # capital_in, purchase, sale, fee, shipping, refund, adjustment, withdrawal
    amount: Mapped[float] = mapped_column(Float)
    order_id: Mapped[int | None] = mapped_column(ForeignKey("orders.id"))
    product_id: Mapped[int | None] = mapped_column(ForeignKey("products.id"))
    note: Mapped[str | None] = mapped_column(String(300))
    is_demo: Mapped[bool] = mapped_column(Boolean, default=False)
    at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class Alert(Base):
    __tablename__ = "alerts"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    severity: Mapped[str] = mapped_column(String(10))  # info|warning|critical
    kind: Mapped[str] = mapped_column(String(50), index=True)
    message: Mapped[str] = mapped_column(Text)
    entity_type: Mapped[str | None] = mapped_column(String(30))
    entity_id: Mapped[int | None] = mapped_column(Integer)
    source: Mapped[str] = mapped_column(String(40), default="system")
    status: Mapped[str] = mapped_column(String(15), default="open", index=True)  # open|acknowledged|resolved
    dedup_key: Mapped[str | None] = mapped_column(String(160), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    resolved_at: Mapped[datetime | None] = mapped_column(DateTime)


class AgentRun(Base):
    __tablename__ = "agent_runs"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    agent: Mapped[str] = mapped_column(String(40), index=True)
    trigger: Mapped[str] = mapped_column(String(20), default="schedule")  # schedule|manual|pipeline
    status: Mapped[str] = mapped_column(String(15), default="running")  # running|success|error
    summary: Mapped[str | None] = mapped_column(Text)
    stats: Mapped[dict] = mapped_column(JSON, default=dict)
    error: Mapped[str | None] = mapped_column(Text)
    started_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime)


class LogEntry(Base):
    """Persisted activity / audit log."""
    __tablename__ = "logs"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    level: Mapped[str] = mapped_column(String(10), index=True)
    source: Mapped[str] = mapped_column(String(40))
    message: Mapped[str] = mapped_column(Text)
    context: Mapped[dict] = mapped_column(JSON, default=dict)
    at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, index=True)


class FinanceSnapshot(Base):
    __tablename__ = "finance_snapshots"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    day: Mapped[str] = mapped_column(String(10), unique=True)  # YYYY-MM-DD
    cash: Mapped[float] = mapped_column(Float)
    committed: Mapped[float] = mapped_column(Float)
    inventory_at_cost: Mapped[float] = mapped_column(Float)
    equity: Mapped[float] = mapped_column(Float)
    revenue_cum: Mapped[float] = mapped_column(Float)
    profit_cum: Mapped[float] = mapped_column(Float)
    at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
