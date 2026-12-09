package com.tufdora.clienteapisync.model

/**
 * Estado clínico de una nota.
 */
enum class EstadoNota {
    ABIERTA,
    CERRADA,
    ;

    companion object {
        /** Normaliza el valor de la API; los desconocidos caen a [ABIERTA]. */
        fun fromApi(raw: String): EstadoNota =
            EstadoNota.entries.firstOrNull { it.name == raw.trim().uppercase() } ?: ABIERTA
    }
}

/**
 * Estado de sincronización local de una nota.
 */
enum class SyncStatus {
    SYNCED,
    PENDING,
    FAILED,
    ;

    companion object {
        /** Normaliza el valor persistido; los desconocidos caen a [PENDING]. */
        fun fromStorage(raw: String): SyncStatus =
            SyncStatus.entries.firstOrNull { it.name == raw.trim().uppercase() } ?: PENDING
    }
}

/**
 * Nota lista para la capa de presentación.
 */
data class Nota(
    val id: String,
    val paciente: String,
    val contenido: String,
    val fechaAtencion: String,
    val estado: EstadoNota,
    val syncStatus: SyncStatus,
    val remoteUpdatedAt: String?,
    val localUpdatedAt: Long,
    val lastSyncError: String? = null,
)
