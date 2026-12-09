"""Herramientas CLI de administración para pruebas locales del servidor."""

from __future__ import annotations

import argparse
import sys

from app.db import DEMO_USERNAME, connect, init_db, resolve_db_path, utc_now_iso
from app.security import hash_password

SEED_NOTA_IDS = (
    "3f8a1c2e-5b74-4d19-9a6f-1c2d3e4f5a01",
    "3f8a1c2e-5b74-4d19-9a6f-1c2d3e4f5a02",
    "3f8a1c2e-5b74-4d19-9a6f-1c2d3e4f5a03",
)

SEED_NOTAS = (
    (
        SEED_NOTA_IDS[0],
        "Firulais",
        "Control post-operatorio sin fiebre; retirar puntos en siete días.",
        "2026-12-01",
        "CERRADA",
    ),
    (
        SEED_NOTA_IDS[1],
        "Luna",
        "Vacuna antirrábica anual aplicada; sin reacciones inmediatas.",
        "2026-12-05",
        "CERRADA",
    ),
    (
        SEED_NOTA_IDS[2],
        "Milo",
        "Curación de herida en pata trasera; continuar antibioticoterapia.",
        "2026-12-07",
        "ABIERTA",
    ),
)


def revoke_tokens(db_path: str | None = None) -> int:
    """Marca todos los tokens activos como revocados y retorna cuántos cambió."""
    resolved = resolve_db_path(db_path)
    init_db(resolved, seed_demo=True)
    with connect(resolved) as conn:
        cursor = conn.execute("UPDATE tokens SET revoked = 1 WHERE revoked = 0")
        conn.commit()
        return cursor.rowcount


def create_user(username: str, password: str, db_path: str | None = None) -> None:
    """Crea un usuario nuevo en la base local."""
    resolved = resolve_db_path(db_path)
    init_db(resolved, seed_demo=True)
    with connect(resolved) as conn:
        conn.execute(
            "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)",
            (username, hash_password(password), utc_now_iso()),
        )
        conn.commit()


def seed_notas(db_path: str | None = None, username: str = "demo") -> int:
    """Inserta notas veterinarias de ejemplo para un usuario y retorna las nuevas."""
    resolved = resolve_db_path(db_path)
    init_db(resolved, seed_demo=username == DEMO_USERNAME)
    with connect(resolved) as conn:
        user = conn.execute(
            "SELECT id FROM users WHERE username = ?",
            (username,),
        ).fetchone()
        if user is None:
            raise SystemExit(
                f"El usuario '{username}' no existe; creálo antes con create-user."
            )
        now = utc_now_iso()
        inserted = 0
        for nota_id, paciente, contenido, fecha_atencion, estado in SEED_NOTAS:
            cursor = conn.execute(
                """
                INSERT OR IGNORE INTO notas (
                    id, user_id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    nota_id,
                    user["id"],
                    paciente,
                    contenido,
                    fecha_atencion,
                    estado,
                    now,
                    now,
                ),
            )
            inserted += cursor.rowcount
        conn.commit()
        return inserted


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="python -m app.cli")
    subparsers = parser.add_subparsers(dest="command", required=True)

    subparsers.add_parser("revoke-tokens", help="Revoca todos los tokens activos")

    create_parser = subparsers.add_parser("create-user", help="Crea un usuario nuevo")
    create_parser.add_argument("username")
    create_parser.add_argument("password")

    seed_parser = subparsers.add_parser(
        "seed-notas", help="Inserta notas veterinarias de ejemplo"
    )
    seed_parser.add_argument("--username", default="demo")

    args = parser.parse_args(argv)
    if args.command == "revoke-tokens":
        count = revoke_tokens()
        print(f"Tokens revocados: {count}")
        return 0
    if args.command == "create-user":
        create_user(args.username, args.password)
        print(f"Usuario creado: {args.username}")
        return 0
    if args.command == "seed-notas":
        count = seed_notas(username=args.username)
        print(f"Notas nuevas: {count}")
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
