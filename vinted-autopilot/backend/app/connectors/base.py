"""Connector interface. A connector is a *data source*: it finds offers, refreshes
price/availability, and finds market comparables. Each connector declares
honestly whether it is live, manual, or demo."""
from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass, field


@dataclass
class RawOffer:
    external_id: str
    title: str
    price: float
    url: str | None = None
    currency: str = "EUR"
    inbound_shipping: float = 0.0
    brand: str | None = None
    category: str = "other"
    condition: str | None = None
    size: str | None = None
    color: str | None = None
    description: str | None = None
    image_url: str | None = None
    available: bool = True
    stock_qty: int | None = None
    seller_name: str | None = None
    seller_url: str | None = None
    seller_rating: float | None = None  # 0-5
    seller_rating_count: int | None = None
    attributes: dict = field(default_factory=dict)


@dataclass
class RawComparable:
    title: str
    price: float
    sold: bool = False
    url: str | None = None


class ConnectorError(RuntimeError):
    pass


class Connector(ABC):
    key: str = ""
    label: str = ""
    # api: official API integration | manual: operator-provided data | demo: synthetic
    kind: str = "manual"
    platform: str = ""

    def enabled(self) -> bool:
        return True

    def status(self) -> dict:
        return {
            "key": self.key, "label": self.label, "kind": self.kind, "platform": self.platform,
            "enabled": self.enabled(), "can_search": self.can_search, "can_refresh": self.can_refresh,
            "can_comparables": self.can_comparables, "notes": self.notes(),
        }

    def notes(self) -> str:
        return ""

    can_search = False
    can_refresh = False
    can_comparables = False

    @abstractmethod
    def search(self, keywords: str, *, max_price: float | None = None, category: str | None = None,
               limit: int = 30) -> list[RawOffer]: ...

    def refresh(self, external_id: str) -> RawOffer | None:
        """Return fresh data for an offer, or None if this connector can't refresh."""
        return None

    def comparables(self, keywords: str, *, limit: int = 30) -> list[RawComparable]:
        return []
