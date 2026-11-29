from app.core import listing_gen as L
from app.services import catalog

BASE = {"title": "Felpa grigia", "brand": "Champion", "category": "clothing", "size": "M", "color": "grigio",
        "source_condition": "good", "verified_condition": "good", "attributes": {}, "image_rights": "own",
        "own_images": ["a.jpg"], "owned": True, "fulfilment_mode": "buy_first"}


def gen(**over):
    return L.generate(product={**BASE, **over}, channel="vinted", channel_cfg=catalog.channel("vinted"),
                      category_cfg=catalog.category("clothing"), price=25)


def test_clean_listing_is_ready():
    d = gen()
    assert not d.blocking
    assert "Champion" in d.title and "tg M" in d.title
    assert "Buone condizioni" in d.description


def test_unverified_condition_blocks_and_is_not_invented():
    d = gen(verified_condition=None)
    assert any(i["code"] == "condition_unverified" for i in d.blocking)
    assert d.condition_text is None


def test_source_images_not_reused():
    d = gen(own_images=[], image_rights="source_only", image_url="http://x/y.jpg")
    assert any(i["code"] == "no_usable_images" for i in d.blocking)
    assert d.images == []


def test_authenticity_claim_flagged():
    d = gen(title="Felpa originale Champion")
    assert any(i["code"] == "unverified_claim" for i in d.blocking)


def test_vinted_requires_owned():
    d = gen(owned=False)
    assert any(i["code"] == "not_owned" for i in d.blocking)


def test_title_respects_channel_limit():
    d = L.generate(product={**BASE, "title": "x " * 100}, channel="subito", channel_cfg=catalog.channel("subito"),
                   category_cfg=catalog.category("clothing"), price=25)
    assert len(d.title) <= catalog.channel("subito")["max_title_len"]
