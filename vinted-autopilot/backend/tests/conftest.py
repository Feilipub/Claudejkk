import os

os.environ.setdefault("DATABASE_URL", "sqlite:///./_pytest_boot.db")
os.environ["AUTOMATION_ENABLED"] = "false"
os.environ["SEED_DEMO"] = "false"
os.environ["ADMIN_TOKEN"] = ""
os.environ["EBAY_CLIENT_ID"] = ""
os.environ["EBAY_CLIENT_SECRET"] = ""

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

from app import db as dbm  # noqa: E402


@pytest.fixture()
def client(tmp_path):
    dbm.configure(f"sqlite:///{tmp_path}/test.db")
    from app.main import app
    with TestClient(app) as c:
        yield c


@pytest.fixture()
def db(client):
    s = dbm.SessionLocal()
    yield s
    s.close()


@pytest.fixture()
def demo_client(tmp_path, monkeypatch):
    from app.config import get_settings
    dbm.configure(f"sqlite:///{tmp_path}/demo.db")
    monkeypatch.setattr(get_settings(), "seed_demo", True)
    from app.main import app
    with TestClient(app) as c:
        yield c
