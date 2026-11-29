"""Ingestion of offers from connectors into Products / Suppliers / history."""
from sqlalchemy.orm import Session

from ..connectors.base import RawComparable, RawOffer
from ..core import scoring
from ..models import MarketComparable, PriceHistory, Product, Supplier, utcnow
from . import catalog


def upsert_supplier(db: Session, platform: str, offer: RawOffer, is_demo: bool = False) -> Supplier | None:
    if not offer.seller_name:
        return None
    s = db.query(Supplier).filter(Supplier.platform == platform, Supplier.name == offer.seller_name).first()
    if not s:
        s = Supplier(name=offer.seller_name, platform=platform, url=offer.seller_url, is_demo=is_demo)
        db.add(s)
    if offer.seller_rating is not None:
        s.rating = offer.seller_rating
    if offer.seller_rating_count is not None:
        s.rating_count = offer.seller_rating_count
    s.reliability = scoring.supplier_reliability(s.rating, s.rating_count, s.orders_ok or 0, s.orders_failed or 0)
    return s


def record_price(db: Session, p: Product, price: float, shipping: float, available: bool, source: str) -> bool:
    """Append price history if something changed. Returns True when changed."""
    last = p.price_history[-1] if p.price_history else None
    changed = (last is None or abs(last.price - price) > 0.009
               or abs((last.inbound_shipping or 0) - shipping) > 0.009 or last.available != available)
    if changed:
        db.add(PriceHistory(product=p, price=price, inbound_shipping=shipping, available=available, source=source))
    p.price, p.inbound_shipping, p.available = price, shipping, available
    p.last_checked_at = utcnow()
    return changed


def ingest_offer(
    db: Session, connector: str, platform: str, offer: RawOffer, *, target_channel: str = "vinted",
    fulfilment_mode: str = "buy_first", is_demo: bool = False,
) -> tuple[Product, bool]:
    catalog.channel(target_channel)  # validates
    p = (db.query(Product)
         .filter(Product.connector == connector, Product.external_id == offer.external_id).first())
    created = p is None
    supplier = upsert_supplier(db, platform, offer, is_demo)
    if created:
        cat = offer.category if offer.category in catalog.categories() else "other"
        p = Product(
            connector=connector, external_id=offer.external_id, source_url=offer.url, title=offer.title,
            brand=offer.brand, category=cat, source_condition=offer.condition, size=offer.size,
            color=offer.color, description=offer.description, attributes=offer.attributes or {},
            image_url=offer.image_url, image_rights="source_only", currency=offer.currency,
            price=offer.price, inbound_shipping=offer.inbound_shipping, available=offer.available,
            stock_qty=offer.stock_qty, target_channel=target_channel, fulfilment_mode=fulfilment_mode,
            supplier=supplier, is_demo=is_demo, status="identified",
        )
        db.add(p)
        db.flush()
    record_price(db, p, offer.price, offer.inbound_shipping, offer.available, "connector")
    return p, created


def add_comparables(db: Session, p: Product, comps: list[RawComparable], channel: str, source: str,
                    replace: bool = True) -> int:
    if replace:
        for c in list(p.comparables):
            if c.source == source:
                p.comparables.remove(c)
    for c in comps:
        p.comparables.append(MarketComparable(channel=channel, title=c.title[:300], price=c.price,
                                              sold=c.sold, url=c.url, source=source))
    return len(comps)
