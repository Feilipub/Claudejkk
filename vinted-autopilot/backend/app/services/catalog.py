"""Loads static data files (channel policies, categories, defaults)."""
import json
from functools import lru_cache

from ..config import DATA_DIR


def _load(name: str) -> dict:
    with open(DATA_DIR / name, encoding="utf-8") as f:
        data = json.load(f)
    return {k: v for k, v in data.items() if not k.startswith("_")}


@lru_cache
def channels() -> dict:
    return _load("channels.json")


@lru_cache
def categories() -> dict:
    return _load("categories.json")


@lru_cache
def defaults() -> dict:
    return _load("defaults.json")


def channel(key: str) -> dict:
    ch = channels()
    if key not in ch:
        raise KeyError(f"unknown channel '{key}'")
    return ch[key]


def category(key: str | None) -> dict:
    cats = categories()
    return cats.get(key or "other", cats["other"])
