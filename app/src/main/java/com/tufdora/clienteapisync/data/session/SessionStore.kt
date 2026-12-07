package com.tufdora.clienteapisync.data.session

import kotlinx.coroutines.flow.Flow

/**
 * Almacén reactivo de sesión autenticada y URL base del servidor.
 */
interface SessionStore {
    val session: Flow<Session?>
    val baseUrl: Flow<String>

    suspend fun saveSession(session: Session)

    suspend fun clearSession()

    suspend fun setBaseUrl(baseUrl: String)

    suspend fun currentToken(): String?

    suspend fun currentBaseUrl(): String
}
