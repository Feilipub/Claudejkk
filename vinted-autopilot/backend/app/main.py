"""FastAPI application: API + scheduler + built frontend (single deployable unit)."""
import logging
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import Depends, FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from sqlalchemy.orm import Session

from . import db as dbm
from .agents import scheduler
from .api.routes import public, router
from .config import get_settings
from .seed import purge_demo, seed
from .security import require_auth

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
log = logging.getLogger("autopilot")


@asynccontextmanager
async def lifespan(app: FastAPI):
    s = get_settings()
    if s.app_env == "production" and not s.admin_token:
        raise RuntimeError("ADMIN_TOKEN must be set in production")
    if not s.admin_token:
        log.warning("ADMIN_TOKEN not set: API is UNAUTHENTICATED (development only)")
    dbm.init_db()
    with dbm.SessionLocal() as db:
        seed(db, s.seed_demo)
    if s.automation_enabled:
        scheduler.start()
    yield
    scheduler.stop()


app = FastAPI(title="Vinted Autopilot — Resale Engine", version="0.1.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=[o.strip() for o in get_settings().cors_origins.split(",")],
                   allow_methods=["*"], allow_headers=["*"])
app.include_router(public)
app.include_router(router)


@app.post("/api/demo/purge", dependencies=[Depends(require_auth)])
def demo_purge(db: Session = Depends(dbm.get_db)):
    return purge_demo(db)


_dist = Path(get_settings().frontend_dist)
if (_dist / "index.html").exists():
    app.mount("/assets", StaticFiles(directory=_dist / "assets"), name="assets")

    @app.get("/{path:path}", include_in_schema=False)
    def spa(path: str):
        if path.startswith("api/"):
            return JSONResponse({"detail": "Not Found"}, status_code=404)
        f = _dist / path
        if path and f.is_file() and _dist in f.resolve().parents:
            return FileResponse(f)
        return FileResponse(_dist / "index.html")
