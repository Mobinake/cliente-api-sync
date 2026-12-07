"""Persistencia SQLite con stdlib sqlite3, esquema y usuario seed de desarrollo."""

from __future__ import annotations

import os
import sqlite3
from datetime import datetime, timezone
from pathlib import Path

from app.security import hash_password

SERVER_DIR = Path(__file__).resolve().parent.parent
DEFAULT_DB_RELATIVE = Path("data") / "notas.db"
DEMO_USERNAME = "demo"
DEMO_PASSWORD = "demo1234"


def resolve_db_path(db_path: str | None = None) -> Path:
    """Resuelve la ruta del archivo SQLite, creando su directorio padre si no existe."""
    raw = db_path or os.getenv("NOTAS_DB_PATH")
    path = Path(raw) if raw else (SERVER_DIR / DEFAULT_DB_RELATIVE)
    if not path.is_absolute():
        path = SERVER_DIR / path
    path.parent.mkdir(parents=True, exist_ok=True)
    return path


def utc_now_iso() -> str:
    """Retorna timestamp actual UTC en formato ISO-8601 terminado en Z."""
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def utc_now_epoch() -> int:
    """Retorna epoch UTC actual en segundos enteros."""
    return int(datetime.now(timezone.utc).timestamp())


def connect(db_path: Path) -> sqlite3.Connection:
    """Abre una conexión SQLite con foreign keys habilitadas y row_factory dict-like."""
    conn = sqlite3.connect(db_path, timeout=10.0, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    return conn


def init_db(db_path: Path, seed_demo: bool = True) -> None:
    """Inicializa tablas, índices y usuario demo de desarrollo si aún no existe."""
    with connect(db_path) as conn:
        conn.execute("PRAGMA journal_mode = WAL")
        conn.executescript(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                created_at TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS tokens (
                token_hash TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                revoked INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL,
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );

            CREATE INDEX IF NOT EXISTS idx_tokens_user_id ON tokens(user_id);

            CREATE TABLE IF NOT EXISTS notas (
                id TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                paciente TEXT NOT NULL,
                contenido TEXT NOT NULL,
                fecha_atencion TEXT NOT NULL,
                estado TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );

            CREATE INDEX IF NOT EXISTS idx_notas_user_order
                ON notas(user_id, fecha_atencion DESC, updated_at DESC);
            """
        )
        if seed_demo:
            existing = conn.execute(
                "SELECT id FROM users WHERE username = ?",
                (DEMO_USERNAME,),
            ).fetchone()
            if existing is None:
                conn.execute(
                    "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)",
                    (DEMO_USERNAME, hash_password(DEMO_PASSWORD), utc_now_iso()),
                )
        conn.commit()
