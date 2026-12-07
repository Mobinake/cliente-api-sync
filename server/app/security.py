"""Utilidades de hash de contraseñas y generación/digest de tokens opacos."""

from __future__ import annotations

import hashlib
import hmac
import secrets

_PBKDF2_ITERATIONS = 100_000
_SALT_BYTES = 16


def hash_password(password: str) -> str:
    """Genera un hash PBKDF2-HMAC-SHA256 con salt aleatorio en formato salt:digest."""
    salt = secrets.token_bytes(_SALT_BYTES)
    digest = hashlib.pbkdf2_hmac(
        "sha256",
        password.encode("utf-8"),
        salt,
        _PBKDF2_ITERATIONS,
    )
    return f"{salt.hex()}:{digest.hex()}"


def verify_password(password: str, stored_hash: str) -> bool:
    """Verifica una contraseña contra un hash almacenado en formato salt:digest."""
    parts = stored_hash.split(":", 1)
    if len(parts) != 2:
        return False
    try:
        salt = bytes.fromhex(parts[0])
        expected = bytes.fromhex(parts[1])
    except ValueError:
        return False
    actual = hashlib.pbkdf2_hmac(
        "sha256",
        password.encode("utf-8"),
        salt,
        _PBKDF2_ITERATIONS,
    )
    return hmac.compare_digest(actual, expected)


def generate_token() -> str:
    """Genera un token opaco URL-safe de 256 bits."""
    return secrets.token_urlsafe(32)


def hash_token(token: str) -> str:
    """Calcula el digest SHA-256 hexadecimal del token para persistirlo de forma segura."""
    return hashlib.sha256(token.encode("utf-8")).hexdigest()
