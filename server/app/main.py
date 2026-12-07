"""Aplicación FastAPI con endpoints de salud, autenticación y notas MedVet."""

from __future__ import annotations

import os
import sqlite3
from collections.abc import Generator
from dataclasses import dataclass
from pathlib import Path
from uuid import UUID

from fastapi import Depends, FastAPI, Header, HTTPException, Response, status

from app.db import connect, init_db, resolve_db_path, utc_now_epoch, utc_now_iso
from app.schemas import (
    HealthResponse,
    LoginRequest,
    LoginResponse,
    MeResponse,
    NotaCreate,
    NotaOut,
    NotaUpdate,
)
from app.security import generate_token, hash_token, verify_password

DEFAULT_TOKEN_TTL_SECONDS = 86_400


@dataclass(frozen=True)
class AuthenticatedUser:
    user_id: int
    username: str
    token_hash: str


def _resolve_ttl(token_ttl_seconds: int | None) -> int:
    if token_ttl_seconds is not None:
        return token_ttl_seconds
    raw = os.getenv("TOKEN_TTL_SECONDS")
    if raw is None:
        return DEFAULT_TOKEN_TTL_SECONDS
    return int(raw)


def _row_to_nota_out(row: sqlite3.Row) -> NotaOut:
    return NotaOut(
        id=row["id"],
        paciente=row["paciente"],
        contenido=row["contenido"],
        fecha_atencion=row["fecha_atencion"],
        estado=row["estado"],
        created_at=row["created_at"],
        updated_at=row["updated_at"],
    )


def _unauthorized(detail: str = "No autenticado") -> HTTPException:
    return HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail=detail,
        headers={"WWW-Authenticate": "Bearer"},
    )


def create_app(
    db_path: str | None = None,
    token_ttl_seconds: int | None = None,
) -> FastAPI:
    """Construye una instancia FastAPI configurada con DB y TTL de tokens."""
    resolved_db: Path = resolve_db_path(db_path)
    ttl_seconds: int = _resolve_ttl(token_ttl_seconds)
    init_db(resolved_db, seed_demo=True)

    app = FastAPI(title="Cliente API Sync - Server", version="0.1.0")

    def get_db() -> Generator[sqlite3.Connection, None, None]:
        conn = connect(resolved_db)
        try:
            yield conn
        finally:
            conn.close()

    def get_current_user(
        authorization: str | None = Header(default=None),
        conn: sqlite3.Connection = Depends(get_db),
    ) -> AuthenticatedUser:
        if not authorization:
            raise _unauthorized("Falta encabezado Authorization")
        parts = authorization.split(" ", 1)
        if len(parts) != 2 or parts[0].lower() != "bearer" or not parts[1].strip():
            raise _unauthorized("Esquema Bearer inválido")

        digest = hash_token(parts[1].strip())
        row = conn.execute(
            """
            SELECT t.token_hash, t.user_id, t.expires_at, t.revoked, u.username
            FROM tokens t
            JOIN users u ON u.id = t.user_id
            WHERE t.token_hash = ?
            """,
            (digest,),
        ).fetchone()

        if row is None or row["revoked"] != 0 or row["expires_at"] <= utc_now_epoch():
            raise _unauthorized("Token inválido o expirado")

        return AuthenticatedUser(
            user_id=row["user_id"],
            username=row["username"],
            token_hash=row["token_hash"],
        )

    @app.get("/health", response_model=HealthResponse)
    def health() -> HealthResponse:
        return HealthResponse(status="ok")

    @app.post("/auth/login", response_model=LoginResponse)
    def login(
        payload: LoginRequest,
        conn: sqlite3.Connection = Depends(get_db),
    ) -> LoginResponse:
        user = conn.execute(
            "SELECT id, username, password_hash FROM users WHERE username = ?",
            (payload.username,),
        ).fetchone()
        if user is None or not verify_password(payload.password, user["password_hash"]):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Credenciales inválidas",
            )

        raw_token = generate_token()
        expires_at = utc_now_epoch() + max(ttl_seconds, 0)
        conn.execute(
            """
            INSERT INTO tokens (token_hash, user_id, expires_at, revoked, created_at)
            VALUES (?, ?, ?, 0, ?)
            """,
            (hash_token(raw_token), user["id"], expires_at, utc_now_iso()),
        )
        conn.commit()
        return LoginResponse(
            access_token=raw_token,
            token_type="bearer",
            expires_in=ttl_seconds,
            username=user["username"],
        )

    @app.get("/auth/me", response_model=MeResponse)
    def me(current_user: AuthenticatedUser = Depends(get_current_user)) -> MeResponse:
        return MeResponse(username=current_user.username)

    @app.post("/auth/logout", status_code=status.HTTP_204_NO_CONTENT)
    def logout(
        current_user: AuthenticatedUser = Depends(get_current_user),
        conn: sqlite3.Connection = Depends(get_db),
    ) -> Response:
        conn.execute(
            "UPDATE tokens SET revoked = 1 WHERE token_hash = ?",
            (current_user.token_hash,),
        )
        conn.commit()
        return Response(status_code=status.HTTP_204_NO_CONTENT)

    @app.get("/notas", response_model=list[NotaOut])
    def list_notas(
        current_user: AuthenticatedUser = Depends(get_current_user),
        conn: sqlite3.Connection = Depends(get_db),
    ) -> list[NotaOut]:
        rows = conn.execute(
            """
            SELECT id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
            FROM notas
            WHERE user_id = ?
            ORDER BY fecha_atencion DESC, updated_at DESC
            """,
            (current_user.user_id,),
        ).fetchall()
        return [_row_to_nota_out(row) for row in rows]

    @app.post("/notas", response_model=NotaOut)
    def create_nota(
        payload: NotaCreate,
        response: Response,
        current_user: AuthenticatedUser = Depends(get_current_user),
        conn: sqlite3.Connection = Depends(get_db),
    ) -> NotaOut:
        nota_id = str(payload.id)
        existing = conn.execute(
            """
            SELECT id, user_id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
            FROM notas
            WHERE id = ?
            """,
            (nota_id,),
        ).fetchone()
        if existing is not None:
            if existing["user_id"] != current_user.user_id:
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail="Conflicto de identificador de nota",
                )
            response.status_code = status.HTTP_200_OK
            return _row_to_nota_out(existing)

        now = utc_now_iso()
        fecha_iso = payload.fecha_atencion.isoformat()
        conn.execute(
            """
            INSERT INTO notas (
                id, user_id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                nota_id,
                current_user.user_id,
                payload.paciente,
                payload.contenido,
                fecha_iso,
                payload.estado,
                now,
                now,
            ),
        )
        conn.commit()
        response.status_code = status.HTTP_201_CREATED
        return NotaOut(
            id=nota_id,
            paciente=payload.paciente,
            contenido=payload.contenido,
            fecha_atencion=fecha_iso,
            estado=payload.estado,
            created_at=now,
            updated_at=now,
        )

    @app.patch("/notas/{nota_id}", response_model=NotaOut)
    def update_nota(
        nota_id: UUID,
        payload: NotaUpdate,
        current_user: AuthenticatedUser = Depends(get_current_user),
        conn: sqlite3.Connection = Depends(get_db),
    ) -> NotaOut:
        nota_id_str = str(nota_id)
        existing = conn.execute(
            """
            SELECT id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
            FROM notas
            WHERE id = ? AND user_id = ?
            """,
            (nota_id_str, current_user.user_id),
        ).fetchone()
        if existing is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Nota no encontrada",
            )

        updates: dict[str, str] = {}
        if payload.paciente is not None:
            updates["paciente"] = payload.paciente
        if payload.contenido is not None:
            updates["contenido"] = payload.contenido
        if payload.fecha_atencion is not None:
            updates["fecha_atencion"] = payload.fecha_atencion.isoformat()
        if payload.estado is not None:
            updates["estado"] = payload.estado

        if not updates:
            return _row_to_nota_out(existing)

        updates["updated_at"] = utc_now_iso()
        assignments = ", ".join(f"{column} = ?" for column in updates)
        params = list(updates.values()) + [nota_id_str, current_user.user_id]
        conn.execute(
            f"UPDATE notas SET {assignments} WHERE id = ? AND user_id = ?",
            params,
        )
        conn.commit()

        updated = conn.execute(
            """
            SELECT id, paciente, contenido, fecha_atencion, estado, created_at, updated_at
            FROM notas
            WHERE id = ? AND user_id = ?
            """,
            (nota_id_str, current_user.user_id),
        ).fetchone()
        return _row_to_nota_out(updated)

    return app


app = create_app()
