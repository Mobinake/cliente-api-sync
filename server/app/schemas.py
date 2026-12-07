"""Esquemas Pydantic del contrato JSON en snake_case."""

from __future__ import annotations

from datetime import date
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, Field, StringConstraints, model_validator

EstadoNota = Literal["ABIERTA", "CERRADA"]
PacienteStr = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]
ContenidoStr = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=2000)]


class HealthResponse(BaseModel):
    status: str


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=80)
    password: str = Field(min_length=1, max_length=200)


class LoginResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: int
    username: str


class MeResponse(BaseModel):
    username: str


class NotaCreate(BaseModel):
    id: UUID
    paciente: PacienteStr
    contenido: ContenidoStr
    fecha_atencion: date
    estado: EstadoNota


class NotaUpdate(BaseModel):
    paciente: PacienteStr | None = None
    contenido: ContenidoStr | None = None
    fecha_atencion: date | None = None
    estado: EstadoNota | None = None

    @model_validator(mode="after")
    def reject_explicit_nulls(self) -> NotaUpdate:
        for field_name in self.model_fields_set:
            if getattr(self, field_name) is None:
                raise ValueError(f"El campo '{field_name}' no puede ser null")
        return self


class NotaOut(BaseModel):
    id: str
    paciente: str
    contenido: str
    fecha_atencion: str
    estado: EstadoNota
    created_at: str
    updated_at: str
