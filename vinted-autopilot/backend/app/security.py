"""Single-operator bearer-token auth. Enabled when ADMIN_TOKEN is set (mandatory in production)."""
import hmac

from fastapi import Header, HTTPException, status

from .config import get_settings


def auth_required() -> bool:
    return bool(get_settings().admin_token)


def require_auth(authorization: str | None = Header(default=None)) -> None:
    token = get_settings().admin_token
    if not token:
        return
    given = (authorization or "").removeprefix("Bearer ").strip()
    if not hmac.compare_digest(given.encode(), token.encode()):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid or missing token",
                            headers={"WWW-Authenticate": "Bearer"})
