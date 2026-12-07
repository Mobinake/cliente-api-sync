package com.tufdora.clienteapisync.data.session

/**
 * Sesión autenticada activa del usuario.
 */
data class Session(
    val token: String,
    val username: String,
)
