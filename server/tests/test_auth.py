from __future__ import annotations

from fastapi.testclient import TestClient

from app.cli import revoke_tokens
from app.main import create_app
from tests.conftest import login_token


def test_health_no_auth(client: TestClient) -> None:
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_login_ok(client: TestClient) -> None:
    response = client.post(
        "/auth/login",
        json={"username": "demo", "password": "demo1234"},
    )
    assert response.status_code == 200
    body = response.json()
    assert body["token_type"] == "bearer"
    assert body["expires_in"] == 3600
    assert body["username"] == "demo"
    assert len(body["access_token"]) > 20


def test_login_invalid_credentials(client: TestClient) -> None:
    response = client.post(
        "/auth/login",
        json={"username": "demo", "password": "wrong"},
    )
    assert response.status_code == 401
    assert response.json() == {"detail": "Credenciales inválidas"}


def test_me_requires_and_accepts_token(client: TestClient) -> None:
    missing = client.get("/auth/me")
    assert missing.status_code == 401
    assert missing.headers["www-authenticate"] == "Bearer"

    invalid = client.get("/auth/me", headers={"Authorization": "Bearer nope"})
    assert invalid.status_code == 401
    assert invalid.headers["www-authenticate"] == "Bearer"

    token = login_token(client)
    valid = client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert valid.status_code == 200
    assert valid.json() == {"username": "demo"}


def test_expired_token_returns_401(db_path: str) -> None:
    app = create_app(db_path=db_path, token_ttl_seconds=0)
    expired_client = TestClient(app)

    token = login_token(expired_client)
    response = expired_client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert response.status_code == 401
    assert response.headers["www-authenticate"] == "Bearer"


def test_revoke_tokens_cli_invalidates_active_tokens(client: TestClient, db_path: str) -> None:
    token = login_token(client)
    assert client.get("/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 200

    revoked_count = revoke_tokens(db_path=db_path)
    assert revoked_count == 1

    after = client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert after.status_code == 401
    assert after.headers["www-authenticate"] == "Bearer"


def test_logout_revokes_current_token(client: TestClient) -> None:
    token = login_token(client)
    headers = {"Authorization": f"Bearer {token}"}

    logout_response = client.post("/auth/logout", headers=headers)
    assert logout_response.status_code == 204

    me_response = client.get("/auth/me", headers=headers)
    assert me_response.status_code == 401
    assert me_response.headers["www-authenticate"] == "Bearer"
