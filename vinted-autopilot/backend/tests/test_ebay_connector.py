"""eBay connector against a mocked transport shaped like the documented Browse API responses.
(Not a live test: real credentials are required for that.)"""
import httpx

from app.config import get_settings
from app.connectors.ebay import EbayConnector

SEARCH = {"itemSummaries": [{
    "itemId": "v1|1234|0", "title": "Nike Air Max 90", "price": {"value": "22.50", "currency": "EUR"},
    "conditionId": "3000", "image": {"imageUrl": "https://i.ebayimg.com/x.jpg"},
    "itemWebUrl": "https://www.ebay.it/itm/1234", "seller": {"username": "shop_it", "feedbackPercentage": "99.0", "feedbackScore": 850},
    "shippingOptions": [{"shippingCost": {"value": "5.90", "currency": "EUR"}}],
    "categories": [{"categoryName": "Scarpe da uomo"}],
}]}


def handler(req: httpx.Request) -> httpx.Response:
    if req.url.path.endswith("/oauth2/token"):
        assert req.headers["authorization"].startswith("Basic ")
        return httpx.Response(200, json={"access_token": "T", "expires_in": 7200})
    assert req.headers["authorization"] == "Bearer T"
    assert req.headers["x-ebay-c-marketplace-id"] == "EBAY_IT"
    if "/item/" in req.url.path:
        return httpx.Response(200, json={**SEARCH["itemSummaries"][0],
                                         "estimatedAvailabilities": [{"estimatedAvailabilityStatus": "OUT_OF_STOCK"}]})
    if "price" in req.url.params["filter"]:
        assert "price:[..30" in req.url.params["filter"]
    return httpx.Response(200, json=SEARCH)


def test_search_and_refresh_parse(monkeypatch):
    s = get_settings()
    monkeypatch.setattr(s, "ebay_client_id", "id")
    monkeypatch.setattr(s, "ebay_client_secret", "secret")
    c = EbayConnector(client=httpx.Client(transport=httpx.MockTransport(handler)))
    assert c.enabled()
    [o] = c.search("nike", max_price=30, category="shoes")
    assert (o.price, o.inbound_shipping, o.condition, o.category) == (22.5, 5.9, "good", "shoes")
    assert o.seller_rating == 4.95 and o.seller_rating_count == 850
    assert c.refresh("v1|1234|0").available is False
    assert c.comparables("nike")[0].price == 22.5


def test_disabled_without_credentials():
    assert not EbayConnector().enabled()
