"""Herramientas CLI de administración para pruebas locales del servidor."""

from __future__ import annotations

import argparse
import sys

from app.db import connect, init_db, resolve_db_path, utc_now_iso
from app.security import hash_password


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


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="python -m app.cli")
    subparsers = parser.add_subparsers(dest="command", required=True)

    subparsers.add_parser("revoke-tokens", help="Revoca todos los tokens activos")

    create_parser = subparsers.add_parser("create-user", help="Crea un usuario nuevo")
    create_parser.add_argument("username")
    create_parser.add_argument("password")

    args = parser.parse_args(argv)
    if args.command == "revoke-tokens":
        count = revoke_tokens()
        print(f"Tokens revocados: {count}")
        return 0
    if args.command == "create-user":
        create_user(args.username, args.password)
        print(f"Usuario creado: {args.username}")
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
