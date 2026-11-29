"""DEMO connector — synthetic data so the full pipeline can be exercised without
credentials. Everything it creates is flagged `is_demo=True` and shown with a
DEMO badge in the UI. Never mistake it for real market data."""
from __future__ import annotations

import hashlib
import random
from datetime import datetime, timezone

from .base import Connector, RawComparable, RawOffer

# (title, brand, category, price, ship, condition, size, color, market_median, sold, active, seller, rating, n)
CATALOG = [
    ("Felpa Champion Reverse Weave grigia", "Champion", "clothing", 9.0, 3.5, "good", "M", "grigio", 28, 9, 14, "luca_vintage", 4.8, 120),
    ("Giacca jeans Levi's Trucker", "Levi's", "clothing", 14.0, 4.0, "very_good", "L", "blu", 42, 12, 18, "mercatino_ro", 4.6, 64),
    ("Nike Air Max 90 bianche", "Nike", "shoes", 22.0, 5.0, "good", "42", "bianco", 55, 15, 30, "sneakerbox_mi", 4.9, 310),
    ("Borsa Furla Metropolis mini", "Furla", "bags", 35.0, 5.0, "very_good", None, "nero", 78, 6, 9, "giulia_closet", 4.7, 41),
    ("Pokemon Rubino Game Boy Advance cartuccia", "Nintendo", "videogames", 18.0, 3.0, "good", None, None, 45, 11, 7, "retrogame_to", 4.9, 205),
    ("Lotto 5 libri Harry Potter Salani", "Salani", "books", 8.0, 4.5, "good", None, None, 25, 7, 10, "libreria_usato", 4.5, 88),
    ("Lego Star Wars 75301 completo", "LEGO", "toys", 16.0, 5.5, "very_good", None, None, 38, 8, 11, "brick_house", 4.8, 150),
    ("Maglione Ralph Lauren lana cable knit", "Ralph Lauren", "clothing", 12.0, 3.5, "good", "S", "blu navy", 35, 10, 20, "second_vita", 4.4, 33),
    ("Cuffie Sony WH-1000XM3", "Sony", "electronics", 45.0, 6.0, "good", None, "nero", 85, 9, 25, "tech_usato_na", 4.2, 19),
    ("Moka Bialetti Venus 6 tazze acciaio", "Bialetti", "home", 6.0, 4.5, "very_good", None, "acciaio", 18, 5, 22, "casa_mia_bo", 4.6, 57),
    ("Zaino Eastpak Padded nero", "Eastpak", "bags", 7.0, 4.0, "good", None, "nero", 19, 6, 35, "studente_fi", 4.1, 12),
    ("Carte Yu-Gi-Oh lotto 100 comuni", "Konami", "collectibles", 5.0, 2.5, None, None, None, 14, 4, 40, "card_shop", 3.9, 8),
    ("Camicia Zara basic bianca", "Zara", "clothing", 4.0, 3.5, "good", "M", "bianco", 9, 3, 80, "svuoto_armadio", 4.3, 22),
    ("Nintendo Switch Joy-Con coppia rossi/blu", "Nintendo", "videogames", 28.0, 4.0, "satisfactory", None, None, 48, 13, 16, "game_corner_pa", 4.0, 45),
    ("Stivali Dr. Martens 1460 pelle", "Dr. Martens", "shoes", 38.0, 6.0, "good", "39", "nero", 82, 10, 15, "punk_wardrobe", 4.7, 73),
    ("Occhiali da sole Ray-Ban Wayfarer", "Ray-Ban", "bags", 30.0, 3.5, "good", None, "nero", 58, 7, 12, "occhiali_store", 3.2, 6),
]


def _id(title: str) -> str:
    return "demo-" + hashlib.sha1(title.encode()).hexdigest()[:10]


class DemoConnector(Connector):
    key = "demo"
    label = "DEMO synthetic data"
    kind = "demo"
    platform = "demo"
    can_search = True
    can_refresh = True
    can_comparables = True

    def notes(self) -> str:
        return "Synthetic data for testing the pipeline. Not real offers. Disable with SEED_DEMO=false."

    def _offer(self, row) -> RawOffer:
        title, brand, cat, price, ship, cond, size, color, _m, _s, _a, seller, rating, n = row
        return RawOffer(
            external_id=_id(title), title=title, price=price, url=None, inbound_shipping=ship, brand=brand,
            category=cat, condition=cond, size=size, color=color, available=True,
            seller_name=seller, seller_rating=rating, seller_rating_count=n,
            description="(demo) Descrizione come fornita dal venditore di origine.",
        )

    def search(self, keywords, *, max_price=None, category=None, limit=30):
        kw = keywords.lower().split()
        out = []
        for row in CATALOG:
            text = f"{row[0]} {row[1]} {row[2]}".lower()
            if kw and kw != ["*"] and not any(k in text for k in kw):
                continue
            if max_price and row[3] > max_price:
                continue
            if category and row[2] != category:
                continue
            out.append(self._offer(row))
        return out[:limit]

    def refresh(self, external_id):
        for row in CATALOG:
            if _id(row[0]) == external_id:
                o = self._offer(row)
                # Deterministic per-day drift: sometimes the price rises or the item sells.
                day = datetime.now(timezone.utc).strftime("%Y-%m-%d")
                rnd = random.Random(f"{external_id}{day}")
                roll = rnd.random()
                if roll < 0.10:
                    o.available = False
                elif roll < 0.25:
                    o.price = round(o.price * rnd.uniform(1.15, 1.6), 2)
                return o
        return None

    def comparables(self, keywords, *, limit=30):
        k = keywords.lower()
        for row in CATALOG:
            if row[0].lower() == k or _id(row[0]) == k:
                median, sold, active = row[8], row[9], row[10]
                rnd = random.Random(row[0])
                comps = []
                for i in range(min(sold + active, limit)):
                    price = round(median * rnd.uniform(0.7, 1.35), 2)
                    comps.append(RawComparable(title=f"{row[0]} (demo comp {i+1})", price=price, sold=i < sold))
                return comps
        return []
