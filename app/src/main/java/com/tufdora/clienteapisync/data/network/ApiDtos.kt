package com.tufdora.clienteapisync.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
)

@Serializable
data class LoginResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Int,
    val username: String,
)

@Serializable
data class MeResponse(
    val username: String,
)

@Serializable
data class NotaDto(
    val id: String,
    val paciente: String,
    val contenido: String,
    @SerialName("fecha_atencion") val fechaAtencion: String,
    val estado: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class NotaCreateDto(
    val id: String,
    val paciente: String,
    val contenido: String,
    @SerialName("fecha_atencion") val fechaAtencion: String,
    val estado: String,
)

@Serializable
data class NotaUpdateDto(
    val paciente: String? = null,
    val contenido: String? = null,
    @SerialName("fecha_atencion") val fechaAtencion: String? = null,
    val estado: String? = null,
)
