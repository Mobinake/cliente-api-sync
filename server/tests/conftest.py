from __future__ import annotations

from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.main import create_app


@pytest.fixture()
def db_path(tmp_path: Path) -> str:
    return str(tmp_path / "test_notas.db")


@pytest.fixture()
def client(db_path: str) -> TestClient:
    app = create_app(db_path=db_path, token_ttl_seconds=3600)
    return TestClient(app)


def login_token(client: TestClient, username: str = "demo", password: str = "demo1234") -> str:
    response = client.post("/auth/login", json={"username": username, "password": password})
    assert response.status_code == 200
    return response.json()["access_token"]
