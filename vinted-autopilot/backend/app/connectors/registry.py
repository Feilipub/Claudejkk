"""Connector registry — single place listing every data source and its honest status."""
from .base import Connector
from .demo import DemoConnector
from .ebay import EbayConnector
from .manual import ManualConnector, UnavailableConnector

_NO_API = ("No public API for third-party data access; automated scraping would breach the platform's "
           "terms. Alternative: record offers via Manual entry / CSV import.")

_REGISTRY: dict[str, Connector] = {}


def _build() -> dict[str, Connector]:
    conns: list[Connector] = [
        EbayConnector(),
        ManualConnector(),
        DemoConnector(),
        UnavailableConnector("vinted", "Vinted", _NO_API + " (Vinted Pro integrations are for registered businesses.)"),
        UnavailableConnector("subito", "Subito.it", _NO_API),
        UnavailableConnector("wallapop", "Wallapop", _NO_API),
        UnavailableConnector("facebook", "Facebook Marketplace",
                             "Meta offers no Marketplace search API for third parties. Use Manual entry."),
    ]
    return {c.key: c for c in conns}


def all_connectors() -> dict[str, Connector]:
    global _REGISTRY
    if not _REGISTRY:
        _REGISTRY = _build()
    return _REGISTRY


def get(key: str) -> Connector | None:
    return all_connectors().get(key)


def override(key: str, conn: Connector) -> None:
    """Test hook."""
    all_connectors()[key] = conn
