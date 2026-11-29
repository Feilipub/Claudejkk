"""Environment configuration (infrastructure only).

Business parameters (capital, margins, weights...) live in the database
`settings` table, seeded from `app/data/defaults.json`, so they can be tuned
from the UI without a redeploy.
"""
from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = BASE_DIR / "data"


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: str = "development"  # development | production
    database_url: str = "sqlite:///./autopilot.db"
    # Single-operator bearer token. Required when app_env=production.
    admin_token: str = ""
    # Background scheduler for the agents.
    automation_enabled: bool = True
    # Seed demo data (clearly flagged DEMO) on first start.
    seed_demo: bool = True
    # Serve the built frontend from this folder if it exists.
    frontend_dist: str = str(BASE_DIR.parent.parent / "frontend" / "dist")

    # eBay Browse API (official). Optional: connector disabled when empty.
    ebay_client_id: str = ""
    ebay_client_secret: str = ""
    ebay_marketplace: str = "EBAY_IT"
    ebay_env: str = "production"  # production | sandbox

    # Notifications for critical alerts. Optional.
    telegram_bot_token: str = ""
    telegram_chat_id: str = ""
    alert_webhook_url: str = ""

    cors_origins: str = "http://localhost:5173"


@lru_cache
def get_settings() -> Settings:
    return Settings()
