from __future__ import annotations

import uuid
from pathlib import Path

from fastapi.testclient import TestClient

from app.cli import SEED_NOTA_IDS, create_user, seed_notas
from app.db import connect
from tests.conftest import login_token


def test_create_nota_and_idempotency(client: TestClient) -> None:
    token = login_token(client)
    headers = {"Authorization": f"Bearer {token}"}
    nota_id = str(uuid.uuid4())
    payload = {
        "id": nota_id,
        "paciente": "Firulais",
        "contenido": "Control post-operatorio sin fiebre",
        "fecha_atencion": "2026-12-07",
        "estado": "ABIERTA",
    }

    created = client.post("/notas", json=payload, headers=headers)
    assert created.status_code == 201
    body = created.json()
    assert body["id"] == nota_id
    assert body["paciente"] == "Firulais"
    assert body["estado"] == "ABIERTA"
    assert body["created_at"].endswith("Z")
    assert body["updated_at"].endswith("Z")

    retry_payload = {
        **payload,
        "paciente": "Otro Nombre Que No Debe Sobrescribir",
        "estado": "CERRADA",
    }
    duplicate = client.post("/notas", json=retry_payload, headers=headers)
    assert duplicate.status_code == 200
    assert duplicate.json() == body


def test_list_notas_ordering(client: TestClient) -> None:
    token = login_token(client)
    headers = {"Authorization": f"Bearer {token}"}

    older = {
        "id": str(uuid.uuid4()),
        "paciente": "Luna",
        "contenido": "Vacuna antirrábica",
        "fecha_atencion": "2026-12-05",
        "estado": "CERRADA",
    }
    newer = {
        "id": str(uuid.uuid4()),
        "paciente": "Milo",
        "contenido": "Curación de herida",
        "fecha_atencion": "2026-12-07",
        "estado": "ABIERTA",
    }
    assert client.post("/notas", json=older, headers=headers).status_code == 201
    assert client.post("/notas", json=newer, headers=headers).status_code == 201

    listing = client.get("/notas", headers=headers)
    assert listing.status_code == 200
    items = listing.json()
    assert [item["paciente"] for item in items] == ["Milo", "Luna"]


def test_patch_nota_and_not_found(client: TestClient) -> None:
    token = login_token(client)
    headers = {"Authorization": f"Bearer {token}"}
    nota_id = str(uuid.uuid4())

    assert (
        client.post(
            "/notas",
            json={
                "id": nota_id,
                "paciente": "Toby",
                "contenido": "Revisión dental",
                "fecha_atencion": "2026-12-07",
                "estado": "ABIERTA",
            },
            headers=headers,
        ).status_code
        == 201
    )

    patched = client.patch(
        f"/notas/{nota_id}",
        json={"estado": "CERRADA", "contenido": "Limpieza completada"},
        headers=headers,
    )
    assert patched.status_code == 200
    assert patched.json()["estado"] == "CERRADA"
    assert patched.json()["contenido"] == "Limpieza completada"
    assert patched.json()["paciente"] == "Toby"

    missing = client.patch(
        f"/notas/{uuid.uuid4()}",
        json={"estado": "CERRADA"},
        headers=headers,
    )
    assert missing.status_code == 404


def test_validation_returns_422(client: TestClient) -> None:
    token = login_token(client)
    headers = {"Authorization": f"Bearer {token}"}

    invalid_create = client.post(
        "/notas",
        json={
            "id": str(uuid.uuid4()),
            "paciente": "   ",
            "contenido": "Texto",
            "fecha_atencion": "2026-12-07",
            "estado": "INVALIDO",
        },
        headers=headers,
    )
    assert invalid_create.status_code == 422

    nota_id = str(uuid.uuid4())
    assert (
        client.post(
            "/notas",
            json={
                "id": nota_id,
                "paciente": "Kira",
                "contenido": "Chequeo",
                "fecha_atencion": "2026-12-07",
                "estado": "ABIERTA",
            },
            headers=headers,
        ).status_code
        == 201
    )
    invalid_patch = client.patch(
        f"/notas/{nota_id}",
        json={"paciente": None},
        headers=headers,
    )
    assert invalid_patch.status_code == 422


def test_user_isolation(client: TestClient, db_path: str) -> None:
    create_user("vet2", "clave5678", db_path=db_path)

    token_demo = login_token(client, "demo", "demo1234")
    token_vet2 = login_token(client, "vet2", "clave5678")

    nota_id = str(uuid.uuid4())
    assert (
        client.post(
            "/notas",
            json={
                "id": nota_id,
                "paciente": "Simba",
                "contenido": "Nota privada de demo",
                "fecha_atencion": "2026-12-07",
                "estado": "ABIERTA",
            },
            headers={"Authorization": f"Bearer {token_demo}"},
        ).status_code
        == 201
    )

    vet2_list = client.get("/notas", headers={"Authorization": f"Bearer {token_vet2}"})
    assert vet2_list.status_code == 200
    assert vet2_list.json() == []

    vet2_patch = client.patch(
        f"/notas/{nota_id}",
        json={"estado": "CERRADA"},
        headers={"Authorization": f"Bearer {token_vet2}"},
    )
    assert vet2_patch.status_code == 404


def test_seed_notas_is_idempotent(db_path: str) -> None:
    assert seed_notas(db_path=db_path) == 3

    with connect(Path(db_path)) as conn:
        rows = conn.execute(
            """
            SELECT n.id, n.estado
            FROM notas n
            JOIN users u ON u.id = n.user_id
            WHERE u.username = ?
            """,
            ("demo",),
        ).fetchall()
    assert {row["id"] for row in rows} == set(SEED_NOTA_IDS)
    assert {row["estado"] for row in rows} == {"ABIERTA", "CERRADA"}

    assert seed_notas(db_path=db_path) == 0

    with connect(Path(db_path)) as conn:
        total = conn.execute(
            """
            SELECT COUNT(*)
            FROM notas n
            JOIN users u ON u.id = n.user_id
            WHERE u.username = ?
            """,
            ("demo",),
        ).fetchone()[0]
    assert total == 3
