"""Outbound notifications for critical alerts (Telegram and/or generic webhook).

Disabled unless configured via env. Failures are logged, never raised."""
import logging
import threading

import httpx

from ..config import get_settings

logger = logging.getLogger("autopilot.notify")


def _send(text: str) -> None:
    s = get_settings()
    try:
        if s.telegram_bot_token and s.telegram_chat_id:
            httpx.post(
                f"https://api.telegram.org/bot{s.telegram_bot_token}/sendMessage",
                json={"chat_id": s.telegram_chat_id, "text": text},
                timeout=10,
            )
        if s.alert_webhook_url:
            httpx.post(s.alert_webhook_url, json={"text": text}, timeout=10)
    except Exception as e:  # pragma: no cover - network
        logger.warning("notification failed: %s", e)


def enabled() -> bool:
    s = get_settings()
    return bool((s.telegram_bot_token and s.telegram_chat_id) or s.alert_webhook_url)


def send(text: str) -> None:
    if enabled():
        threading.Thread(target=_send, args=(text,), daemon=True).start()
