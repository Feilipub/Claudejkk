"""eBay Browse API connector (official API).

Requires an eBay developer application (https://developer.ebay.com):
EBAY_CLIENT_ID / EBAY_CLIENT_SECRET. Uses the OAuth client-credentials flow
with the public `api_scope`. Disabled when credentials are missing.

Notes / limits:
  * The Browse API returns ACTIVE listings only. Sold-price data requires the
    Marketplace Insights API, which eBay restricts to approved partners — so
    eBay comparables here are asking prices (confidence is lowered accordingly).
  * Default rate limit for Browse is 5,000 calls/day; the scout batches calls.
  * Buying on eBay is NOT automated: purchases are always manual.
"""
from __future__ import annotations

import base64
import time

import httpx

from ..config import get_settings
from .base import Connector, ConnectorError, RawComparable, RawOffer

CONDITION_MAP = {
    "1000": "new_with_tags", "1500": "new_without_tags", "1750": "new_without_tags",
    "2750": "very_good", "3000": "good", "4000": "very_good", "5000": "good", "6000": "satisfactory",
    "7000": "for_parts",
}


class EbayConnector(Connector):
    key = "ebay"
    label = "eBay Browse API"
    kind = "api"
    platform = "ebay"
    can_search = True
    can_refresh = True
    can_comparables = True

    def __init__(self, client: httpx.Client | None = None):
        self._client = client
        self._token: str | None = None
        self._token_exp = 0.0

    @property
    def _base(self) -> str:
        return "https://api.sandbox.ebay.com" if get_settings().ebay_env == "sandbox" else "https://api.ebay.com"

    def enabled(self) -> bool:
        s = get_settings()
        return bool(s.ebay_client_id and s.ebay_client_secret)

    def notes(self) -> str:
        if not self.enabled():
            return "Disabled: set EBAY_CLIENT_ID and EBAY_CLIENT_SECRET (free eBay developer account)."
        return f"Live: official Browse API on {get_settings().ebay_marketplace}. Active listings only (no sold data)."

    def _http(self) -> httpx.Client:
        if self._client is None:
            self._client = httpx.Client(timeout=20)
        return self._client

    def _auth(self) -> str:
        if self._token and time.time() < self._token_exp - 60:
            return self._token
        s = get_settings()
        basic = base64.b64encode(f"{s.ebay_client_id}:{s.ebay_client_secret}".encode()).decode()
        r = self._http().post(
            f"{self._base}/identity/v1/oauth2/token",
            headers={"Authorization": f"Basic {basic}", "Content-Type": "application/x-www-form-urlencoded"},
            data={"grant_type": "client_credentials", "scope": "https://api.ebay.com/oauth/api_scope"},
        )
        if r.status_code != 200:
            raise ConnectorError(f"eBay auth failed: HTTP {r.status_code} {r.text[:200]}")
        body = r.json()
        self._token = body["access_token"]
        self._token_exp = time.time() + int(body.get("expires_in", 7200))
        return self._token

    def _get(self, path: str, params: dict | None = None) -> dict:
        if not self.enabled():
            raise ConnectorError("eBay connector not configured")
        r = self._http().get(
            f"{self._base}{path}", params=params,
            headers={"Authorization": f"Bearer {self._auth()}",
                     "X-EBAY-C-MARKETPLACE-ID": get_settings().ebay_marketplace},
        )
        if r.status_code == 404:
            return {}
        if r.status_code != 200:
            raise ConnectorError(f"eBay API error: HTTP {r.status_code} {r.text[:200]}")
        return r.json()

    @staticmethod
    def _to_offer(it: dict) -> RawOffer:
        ship = 0.0
        opts = it.get("shippingOptions") or []
        if opts and opts[0].get("shippingCost"):
            ship = float(opts[0]["shippingCost"].get("value", 0) or 0)
        seller = it.get("seller") or {}
        fb_pct = seller.get("feedbackPercentage")
        avail = True
        for a in it.get("estimatedAvailabilities") or []:
            if a.get("estimatedAvailabilityStatus") == "OUT_OF_STOCK":
                avail = False
        return RawOffer(
            external_id=it["itemId"],
            title=it.get("title", ""),
            price=float((it.get("price") or {}).get("value", 0) or 0),
            currency=(it.get("price") or {}).get("currency", "EUR"),
            url=it.get("itemWebUrl"),
            inbound_shipping=ship,
            condition=CONDITION_MAP.get(str(it.get("conditionId", "")), it.get("condition")),
            image_url=(it.get("image") or {}).get("imageUrl"),
            available=avail,
            seller_name=seller.get("username"),
            seller_rating=(float(fb_pct) / 20.0) if fb_pct else None,  # 100% -> 5.0
            seller_rating_count=seller.get("feedbackScore"),
            brand=it.get("brand"),
            attributes={"ebay_category": ((it.get("categories") or [{}])[0]).get("categoryName")},
        )

    def search(self, keywords, *, max_price=None, category=None, limit=30):
        params = {"q": keywords, "limit": str(min(limit, 200))}
        filters = ["buyingOptions:{FIXED_PRICE}", "itemLocationCountry:IT"]
        if max_price:
            filters.append(f"price:[..{max_price}],priceCurrency:EUR")
        params["filter"] = ",".join(filters)
        data = self._get("/buy/browse/v1/item_summary/search", params)
        out = [self._to_offer(it) for it in data.get("itemSummaries", [])]
        for o in out:
            o.category = category or "other"
        return out

    def refresh(self, external_id):
        data = self._get(f"/buy/browse/v1/item/{external_id}")
        if not data:
            return RawOffer(external_id=external_id, title="", price=0, available=False)
        return self._to_offer(data)

    def comparables(self, keywords, *, limit=30):
        data = self._get("/buy/browse/v1/item_summary/search",
                         {"q": keywords, "limit": str(limit), "filter": "buyingOptions:{FIXED_PRICE}"})
        return [RawComparable(title=it.get("title", ""), price=float(it["price"]["value"]), sold=False,
                              url=it.get("itemWebUrl"))
                for it in data.get("itemSummaries", []) if it.get("price")]
