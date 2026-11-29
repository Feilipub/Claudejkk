"""First-start seeding: settings, initial capital, optional DEMO data."""
from sqlalchemy.orm import Session

from .models import (
    LedgerEntry, Listing, MarketComparable, Order, OrderEvent, PriceHistory, Product, PurchaseRequest,
    SearchQuery, Supplier,
)
from .services import activity, settings_store


def seed(db: Session, demo: bool) -> None:
    settings_store.seed(db)
    if db.query(LedgerEntry).count() == 0:
        amount = float(settings_store.get(db, "capital.initial"))
        db.add(LedgerEntry(kind="capital_in", amount=amount, note="Initial capital (edit in Financial Center)"))
        activity.log(db, "system", f"Initial capital EUR {amount:.2f} recorded")
    if demo and db.query(SearchQuery).filter(SearchQuery.connector == "demo").count() == 0 \
            and db.query(Product).count() == 0:
        db.add(SearchQuery(keywords="*", connector="demo", target_channel="vinted"))
        activity.log(db, "system", "DEMO search query created (synthetic data)")
    db.commit()


def purge_demo(db: Session) -> dict:
    ids = [p.id for p in db.query(Product.id).filter(Product.is_demo.is_(True))]
    order_ids = [o.id for o in db.query(Order.id).filter(Order.product_id.in_(ids))] if ids else []
    n = {"products": len(ids), "orders": len(order_ids)}
    if order_ids:
        db.query(OrderEvent).filter(OrderEvent.order_id.in_(order_ids)).delete(synchronize_session=False)
    db.query(LedgerEntry).filter(LedgerEntry.is_demo.is_(True)).delete(synchronize_session=False)
    if ids:
        db.query(PurchaseRequest).filter(PurchaseRequest.product_id.in_(ids)).delete(synchronize_session=False)
        db.query(Order).filter(Order.id.in_(order_ids)).delete(synchronize_session=False)
        db.query(Listing).filter(Listing.product_id.in_(ids)).delete(synchronize_session=False)
        db.query(MarketComparable).filter(MarketComparable.product_id.in_(ids)).delete(synchronize_session=False)
        db.query(PriceHistory).filter(PriceHistory.product_id.in_(ids)).delete(synchronize_session=False)
        db.query(Product).filter(Product.id.in_(ids)).delete(synchronize_session=False)
    db.query(Supplier).filter(Supplier.is_demo.is_(True)).delete(synchronize_session=False)
    db.query(SearchQuery).filter(SearchQuery.connector == "demo").delete(synchronize_session=False)
    activity.log(db, "operator", f"Demo data purged: {n}")
    db.commit()
    return n
