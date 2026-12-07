package com.tufdora.clienteapisync.data.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Valida y normaliza la URL base del servidor ingresada por el usuario.
 */
object BaseUrlNormalizer {

    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        if (parsed.query != null || parsed.fragment != null) return null
        val normalized = parsed.toString()
        return if (normalized.endsWith("/")) normalized else "$normalized/"
    }
}
