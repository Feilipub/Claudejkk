"""Manual / CSV connector — the functional alternative for platforms without a
public API (Vinted, Subito, Wallapop, Facebook Marketplace).

The operator browses the platform normally and records offers via the UI form
or a CSV file. No scraping, no automated access to those platforms.

CSV columns (header required; only title, price are mandatory):
  title,price,url,inbound_shipping,brand,category,condition,size,color,
  description,image_url,seller_name,seller_url,seller_rating,seller_rating_count,
  platform,external_id,available
"""
from __future__ import annotations

import csv
import hashlib
import io

from .base import Connector, RawOffer

VALID_CONDITIONS = {"new_with_tags", "new_without_tags", "very_good", "good", "satisfactory", "for_parts"}


def _f(v, default=None):
    try:
        return float(str(v).replace(",", ".")) if v not in (None, "") else default
    except ValueError:
        return default


def parse_csv(text: str) -> tuple[list[tuple[str, RawOffer]], list[str]]:
    """Returns ([(platform, offer)], errors)."""
    rows, errors = [], []
    reader = csv.DictReader(io.StringIO(text.lstrip("﻿")))
    for n, r in enumerate(reader, start=2):
        r = {(k or "").strip().lower(): (v or "").strip() for k, v in r.items()}
        title, price = r.get("title"), _f(r.get("price"))
        if not title or price is None or price < 0:
            errors.append(f"line {n}: title and a valid price are required")
            continue
        cond = r.get("condition") or None
        if cond and cond not in VALID_CONDITIONS:
            errors.append(f"line {n}: unknown condition '{cond}' (kept as free text)")
        ext = r.get("external_id") or hashlib.sha1(f"{r.get('url')}|{title}|{price}".encode()).hexdigest()[:16]
        rows.append((r.get("platform") or "manual", RawOffer(
            external_id=ext, title=title, price=price, url=r.get("url") or None,
            inbound_shipping=_f(r.get("inbound_shipping"), 0.0), brand=r.get("brand") or None,
            category=r.get("category") or "other", condition=cond, size=r.get("size") or None,
            color=r.get("color") or None, description=r.get("description") or None,
            image_url=r.get("image_url") or None, seller_name=r.get("seller_name") or None,
            seller_url=r.get("seller_url") or None, seller_rating=_f(r.get("seller_rating")),
            seller_rating_count=int(_f(r.get("seller_rating_count"), 0) or 0) or None,
            available=(r.get("available", "true").lower() not in ("false", "0", "no")),
        )))
    return rows, errors


class ManualConnector(Connector):
    key = "manual"
    label = "Manual entry / CSV import"
    kind = "manual"
    platform = "any"

    def notes(self) -> str:
        return ("Operator-entered data. Use for Vinted, Subito, Wallapop, Facebook Marketplace and suppliers "
                "without an API. Prices are re-checked manually (the monitor flags stale items).")

    def search(self, keywords, **kw):
        return []


class UnavailableConnector(Connector):
    """Declares a platform we deliberately do NOT automate, and why."""
    kind = "unavailable"

    def __init__(self, key: str, label: str, reason: str):
        self.key, self.label, self.platform, self._reason = key, label, key, reason

    def enabled(self) -> bool:
        return False

    def notes(self) -> str:
        return self._reason

    def search(self, keywords, **kw):
        return []
