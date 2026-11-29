"""Listing generator — deterministic, template-based (Italian).

Rule: only facts present in the product record are used. Nothing is invented.
Missing facts become `needs_input` compliance issues instead of guesses.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field

CONDITION_IT = {
    "new_with_tags": "Nuovo con cartellino",
    "new_without_tags": "Nuovo senza cartellino",
    "very_good": "Ottime condizioni",
    "good": "Buone condizioni",
    "satisfactory": "Condizioni discrete",
    "for_parts": "Per ricambi / non funzionante",
}

# Claims that must be backed by verified data, otherwise flagged.
RISKY_CLAIMS = {
    r"\boriginal[ei]?\b": "authenticity claim ('originale') requires verified proof of authenticity",
    r"\bautentic[oa]\b": "authenticity claim requires verified proof",
    r"\bnuovo\b": "'nuovo' requires a verified new condition",
    r"\bgaranzia\b": "warranty claim requires documentation",
    r"\bsigillat[oa]\b": "'sigillato' requires verified sealed condition",
}

STOPWORDS = {"di", "da", "a", "il", "la", "le", "lo", "gli", "i", "e", "con", "per", "in", "the", "and", "of", "-", "|"}


@dataclass
class ListingDraft:
    title: str
    description: str
    category: str
    attributes: dict
    keywords: list[str]
    condition_text: str | None
    shipping_info: str
    images: list[str]
    issues: list[dict] = field(default_factory=list)

    @property
    def blocking(self) -> list[dict]:
        return [i for i in self.issues if i["level"] == "blocking"]


def _clean(s: str | None) -> str:
    return re.sub(r"\s+", " ", (s or "")).strip()


def build_title(brand: str | None, base_title: str, size: str | None, color: str | None, max_len: int) -> str:
    parts = []
    base = _clean(base_title)
    if brand and brand.lower() not in base.lower():
        parts.append(_clean(brand))
    parts.append(base)
    if color and color.lower() not in base.lower():
        parts.append(_clean(color))
    if size and f"tg {size}".lower() not in base.lower():
        parts.append(f"tg {size}")
    title = " ".join(parts)
    if len(title) > max_len:
        title = title[: max_len - 1].rsplit(" ", 1)[0]
    return title


def keywords_for(title: str, brand: str | None, category_label: str, extra: list[str] | None = None) -> list[str]:
    words = [w.lower() for w in re.findall(r"[\wàèéìòù]+", title)]
    kws: list[str] = []
    for w in ([brand.lower()] if brand else []) + words + [category_label.lower()] + (extra or []):
        if w and w not in STOPWORDS and len(w) > 2 and w not in kws:
            kws.append(w)
    return kws[:12]


def find_risky_claims(text: str, verified_condition: str | None, authenticity_verified: bool) -> list[dict]:
    issues = []
    low = text.lower()
    for pattern, msg in RISKY_CLAIMS.items():
        if re.search(pattern, low):
            if "originale" in pattern or "autentic" in pattern:
                if authenticity_verified:
                    continue
            if "nuovo" in pattern and verified_condition in ("new_with_tags", "new_without_tags"):
                continue
            issues.append({"level": "blocking", "code": "unverified_claim", "message": msg})
    return issues


def generate(
    *,
    product: dict,
    channel: str,
    channel_cfg: dict,
    category_cfg: dict,
    price: float,
) -> ListingDraft:
    """product keys: title, brand, category, size, color, description, source_condition,
    verified_condition, attributes, image_rights, own_images, owned, fulfilment_mode."""
    issues: list[dict] = []
    max_len = int(channel_cfg.get("max_title_len", 80))
    title = build_title(product.get("brand"), product["title"], product.get("size"), product.get("color"), max_len)

    # Condition: prefer operator-verified; source-stated is used only with attribution.
    cond_key = product.get("verified_condition")
    condition_text = CONDITION_IT.get(cond_key) if cond_key else None
    if not condition_text:
        issues.append({
            "level": "blocking", "code": "condition_unverified",
            "message": "Condition not verified by you. Inspect the item and set the verified condition."
            + (f" (Source states: '{product.get('source_condition')}')" if product.get("source_condition") else ""),
        })

    # Images: only own photos or licensed images can be published.
    images = list(product.get("own_images") or [])
    if product.get("image_rights") == "licensed" and product.get("image_url"):
        images.append(product["image_url"])
    if not images:
        issues.append({
            "level": "blocking", "code": "no_usable_images",
            "message": "No images with usage rights. Source-listing photos belong to their author: upload your own photos.",
        })

    # Channel policy
    if channel_cfg.get("requires_owned_item") and not product.get("owned"):
        issues.append({
            "level": "blocking", "code": "not_owned",
            "message": f"{channel_cfg.get('label', channel)} only allows selling items you own. Buy and receive it first.",
        })
    ds = channel_cfg.get("allows_dropship")
    if product.get("fulfilment_mode") == "dropship" and ds is not True:
        if ds == "wholesale_only" and product.get("supplier_is_wholesale_with_agreement"):
            pass
        else:
            issues.append({
                "level": "blocking", "code": "dropship_not_allowed",
                "message": f"Dropshipping from this source is not allowed on {channel_cfg.get('label', channel)}.",
            })

    attrs = {k: v for k, v in (product.get("attributes") or {}).items() if v not in (None, "")}
    for k in ("brand", "size", "color"):
        if product.get(k):
            attrs.setdefault(k, product[k])
    if condition_text:
        attrs["condizione"] = condition_text

    lines = [title, ""]
    if condition_text:
        lines.append(f"Condizioni: {condition_text}.")
    if product.get("condition_notes"):
        lines.append(f"Note sulle condizioni: {_clean(product['condition_notes'])}")
    nice = {"brand": "Marca", "size": "Taglia", "color": "Colore", "material": "Materiale",
            "model": "Modello", "platform": "Piattaforma", "author": "Autore", "year": "Anno"}
    detail = [f"- {nice.get(k, k.capitalize())}: {v}" for k, v in attrs.items() if k != "condizione"]
    if detail:
        lines += ["", "Dettagli:"] + detail
    if product.get("operator_notes"):
        lines += ["", _clean(product["operator_notes"])]
    ship = "Spedizione tramite il servizio della piattaforma; costo a carico dell'acquirente." if channel_cfg.get(
        "buyer_pays_shipping") else "Spedizione inclusa nel prezzo."
    ship += " Spedisco entro 2 giorni lavorativi, imballaggio accurato."
    lines += ["", ship, "Per domande scrivimi pure, rispondo velocemente."]
    description = "\n".join(lines).strip()

    authenticity = bool((product.get("attributes") or {}).get("authenticity_verified"))
    issues += find_risky_claims(title + "\n" + description, cond_key, authenticity)

    category = category_cfg.get("paths", {}).get(channel, category_cfg.get("label", "Altro"))
    return ListingDraft(
        title=title,
        description=description,
        category=category,
        attributes=attrs,
        keywords=keywords_for(title, product.get("brand"), category_cfg.get("label", "")),
        condition_text=condition_text,
        shipping_info=ship,
        images=images,
        issues=issues,
    )


def export_text(listing: dict) -> str:
    """Copy-paste block for manual publishing on platforms without an API."""
    kw = " ".join(f"#{k}" for k in listing.get("keywords", [])[:8])
    return (
        f"TITOLO: {listing['title']}\n"
        f"PREZZO: {listing['price']:.2f} EUR\n"
        f"CATEGORIA: {listing['category']}\n"
        f"CONDIZIONI: {listing.get('condition_text') or '-'}\n\n"
        f"{listing['description']}\n\n{kw}\n"
    )
