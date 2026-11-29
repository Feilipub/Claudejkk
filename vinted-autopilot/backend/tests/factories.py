"""Test fixtures as factory functions (no inline magic numbers in tests)."""

CHEAP_HOODIE = {
    "title": "Felpa Champion grigia", "price": 9.0, "inbound_shipping": 3.0, "brand": "Champion",
    "category": "clothing", "condition": "good", "size": "M", "seller_name": "seller_a",
    "seller_rating": 4.8, "seller_rating_count": 100, "target_channel": "vinted",
}
MARKET_COMPS = [  # (price, sold)
    (25, True), (27, True), (28, True), (30, True), (32, False), (26, True), (29, False), (31, True),
]


def comps_payload(rows=MARKET_COMPS):
    return [{"title": f"comp {i}", "price": p, "sold": s} for i, (p, s) in enumerate(rows)]


def create_viable_product(client, **over):
    body = {**CHEAP_HOODIE, **over}
    p = client.post("/api/products", json=body).json()
    return client.post(f"/api/products/{p['id']}/comparables", json=comps_payload()).json()
