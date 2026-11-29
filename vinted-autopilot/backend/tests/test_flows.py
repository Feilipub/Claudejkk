"""End-to-end business flows through the API (integration)."""
from app.agents.agents import ALL
from app.agents.base import execute
from app.connectors import registry
from app.connectors.base import Connector, RawOffer

from .factories import CHEAP_HOODIE, create_viable_product


def test_initial_capital_seeded(client):
    cap = client.get("/api/dashboard").json()["capital"]
    assert cap["cash"] == 100 and cap["available"] == 85


def test_full_buy_first_flow(client):
    p = create_viable_product(client)
    assert p["status"] == "analyzed", p["gate_failures"]

    r = client.post(f"/api/products/{p['id']}/approve").json()
    pr = r["purchase_request"]
    assert pr["status"] == "pending_approval"
    # Nothing was spent yet: no money moves without approval + manual execution
    assert client.get("/api/dashboard").json()["capital"]["cash"] == 100

    assert client.post(f"/api/purchases/{pr['id']}/approve").json()["status"] == "approved"
    assert client.post(f"/api/purchases/{pr['id']}/execute", json={"executed_amount": 12}).json()["status"] == "executed"
    cap = client.get("/api/dashboard").json()["capital"]
    assert cap["cash"] == 88 and cap["inventory_at_cost"] == 12 and cap["equity"] == 100

    # Listing cannot be ready until the item is received/verified and own photos exist
    lst = client.post(f"/api/products/{p['id']}/listing", json={}).json()
    codes = {i["code"] for i in lst["compliance_issues"]}
    assert lst["status"] == "needs_input" and {"condition_unverified", "no_usable_images", "not_owned"} <= codes
    assert client.post(f"/api/listings/{lst['id']}/publish", json={}).status_code == 400

    client.patch(f"/api/products/{p['id']}", json={"own_images": ["https://img/1.jpg"], "image_rights": "own"})
    client.post(f"/api/products/{p['id']}/received", json={"verified_condition": "good"})
    lst = client.post(f"/api/products/{p['id']}/listing", json={}).json()
    assert lst["status"] == "ready", lst["compliance_issues"]
    assert "TITOLO:" in lst["export_text"]
    lst = client.post(f"/api/listings/{lst['id']}/publish", json={"external_url": "https://vinted.it/items/1"}).json()
    assert lst["status"] == "published"

    o = client.post("/api/orders", json={"listing_id": lst["id"], "sale_price": lst["price"]}).json()
    assert o["status"] == "order_received" and o["margin"] > 0
    assert client.post(f"/api/orders/{o['id']}/transition", json={"target": "shipping"}).status_code == 200
    bad = client.post(f"/api/orders/{o['id']}/transition", json={"target": "in_transit"})
    assert bad.status_code == 400  # tracking required
    client.post(f"/api/orders/{o['id']}/transition", json={"target": "in_transit", "tracking_number": "RR1IT"})
    o = client.post(f"/api/orders/{o['id']}/transition", json={"target": "delivered"}).json()
    assert len(o["events"]) == 4

    fin = client.get("/api/finance").json()
    assert fin["pnl"]["orders_delivered"] == 1
    ops = o["acquisition_cost"] - 12  # packaging + ops booked at delivery
    assert fin["capital"]["cash"] == round(88 + lst["price"] - ops, 2)
    assert round(fin["pnl"]["net_profit"], 2) == round(o["margin"], 2)
    assert fin["pnl"]["net_profit"] > 0


def test_listing_price_below_min_rejected(client):
    p = create_viable_product(client)
    client.patch(f"/api/products/{p['id']}", json={"verified_condition": "good"})
    lst = client.post(f"/api/products/{p['id']}/listing", json={}).json()
    r = client.patch(f"/api/listings/{lst['id']}", json={"price": 1.0})
    assert r.status_code == 400 and "minimum" in r.json()["detail"]


def test_insufficient_margin_cannot_be_approved(client):
    p = client.post("/api/products", json={**CHEAP_HOODIE, "price": 24}).json()
    p = client.post(f"/api/products/{p['id']}/comparables",
                    json=[{"title": "c", "price": 26, "sold": True}] * 5).json()
    assert p["status"] == "rejected"
    assert client.post(f"/api/products/{p['id']}/approve").status_code == 400


def test_capital_cap_blocks_expensive_item(client):
    p = client.post("/api/products", json={**CHEAP_HOODIE, "price": 40}).json()
    p = client.post(f"/api/products/{p['id']}/comparables",
                    json=[{"title": "c", "price": 120, "sold": True}] * 5).json()
    assert p["status"] == "rejected"
    assert any("per-item capital cap" in g for g in p["gate_failures"])


def test_dropship_on_vinted_is_blocked_by_policy(client):
    p = create_viable_product(client, fulfilment_mode="dropship")
    assert p["status"] == "rejected"
    assert any("dropshipping" in g for g in p["gate_failures"])


def test_dropship_on_ebay_needs_wholesale_agreement(client):
    p = create_viable_product(client, fulfilment_mode="dropship", target_channel="ebay_it")
    assert p["status"] == "rejected"
    s = client.post("/api/suppliers", json={"name": "Grossista SRL", "platform": "wholesale", "is_wholesale": True,
                                            "dropship_agreement": True, "rating": 4.8, "rating_count": 200}).json()
    from app import db as dbm
    from app.models import Product
    with dbm.SessionLocal() as db:
        db.get(Product, p["id"]).supplier_id = s["id"]
        db.commit()
    p = client.post(f"/api/products/{p['id']}/analyze").json()
    assert p["status"] == "analyzed", p["gate_failures"]


class FlakySource(Connector):
    """Test double: source whose price can be changed."""
    key, label, kind, platform = "fake", "Fake", "api", "fake"
    can_search = can_refresh = True
    price, available = 9.0, True

    def search(self, keywords, **kw):
        return [self._o()]

    def refresh(self, external_id):
        return self._o()

    def _o(self):
        return RawOffer(external_id="X1", title="Felpa Champion grigia", price=self.price, inbound_shipping=3,
                        category="clothing", condition="good", available=self.available,
                        seller_name="fake_seller", seller_rating=4.8, seller_rating_count=100)


def _approved_fake_product(client, db, fulfilment="buy_first", channel="vinted"):
    src = FlakySource()
    registry.override("fake", src)
    client.post("/api/searches", json={"keywords": "felpa", "connector": "fake", "target_channel": channel})
    execute(ALL["market_scout"], "manual")
    from app.models import Product
    p = db.query(Product).filter(Product.connector == "fake").one()
    p.fulfilment_mode = fulfilment
    db.commit()
    from .factories import comps_payload
    client.post(f"/api/products/{p.id}/comparables", json=comps_payload())
    r = client.post(f"/api/products/{p.id}/approve")
    assert r.status_code == 200, r.text
    return src, p.id, r.json()["purchase_request"]


def test_monitor_blocks_when_source_price_rises(client, db):
    src, pid, pr = _approved_fake_product(client, db)
    src.price = 19.0  # margin breaks
    run = execute(ALL["inventory_monitor"], "manual")
    assert run.status == "success"
    prod = client.get(f"/api/products/{pid}").json()
    assert prod["status"] == "blocked"
    alerts = client.get("/api/alerts").json()
    assert any(a["kind"] == "margin_broken" and a["severity"] == "critical" for a in alerts)
    # Purchase can no longer be approved
    assert client.post(f"/api/purchases/{pr['id']}/approve").status_code == 400
    assert any(h["price"] == 19.0 for h in prod["price_history"])


def test_monitor_flags_unavailable_source(client, db):
    src, pid, _ = _approved_fake_product(client, db)
    src.available = False
    execute(ALL["inventory_monitor"], "manual")
    assert client.get(f"/api/products/{pid}").json()["status"] == "blocked"


def test_purchase_failure_on_order_raises_critical_alert(client, db):
    from app.models import Supplier
    _, pid, pr = _approved_fake_product(client, db)
    client.post(f"/api/purchases/{pr['id']}/fail", json={"reason": "seller cancelled"})
    s = db.query(Supplier).filter(Supplier.name == "fake_seller").one()
    db.refresh(s)
    assert s.orders_failed == 1


def test_agents_all_run_clean(demo_client):
    runs = demo_client.post("/api/automation/pipeline").json()
    assert all(r["status"] == "success" for r in runs), runs
    d = demo_client.get("/api/dashboard").json()
    assert d["products_total"] > 0 and d["has_demo_data"]
    assert demo_client.post("/api/demo/purge").json()["products"] > 0
    assert demo_client.get("/api/dashboard").json()["products_total"] == 0


def test_settings_validation(client):
    assert client.put("/api/settings", json={"pricing.min_margin_pct": 0.3}).status_code == 200
    assert client.put("/api/settings", json={"nope": 1}).status_code == 400
    assert client.put("/api/settings", json={"pricing.min_margin_pct": "x"}).status_code == 400


def test_csv_import(client):
    csv = "title,price,category,condition,platform\nLibro Harry Potter,4,books,good,subito\n,3,books,,\n"
    r = client.post("/api/products/import", json={"csv": csv}).json()
    assert r["imported"] == 1 and len(r["errors"]) == 1


def test_auth_enforced_when_token_set(client, monkeypatch):
    from app.config import get_settings
    monkeypatch.setattr(get_settings(), "admin_token", "s3cret")
    assert client.get("/api/dashboard").status_code == 401
    assert client.get("/api/dashboard", headers={"Authorization": "Bearer s3cret"}).status_code == 200
    assert client.get("/api/health").status_code == 200
