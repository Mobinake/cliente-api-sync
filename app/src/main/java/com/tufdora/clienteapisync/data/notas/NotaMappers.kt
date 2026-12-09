package com.tufdora.clienteapisync.data.notas

import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.network.NotaDto
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import java.time.Instant

/**
 * Convierte la fila Room al modelo de dominio.
 */
fun NotaEntity.toDomain(): Nota = Nota(
    id = id,
    paciente = paciente,
    contenido = contenido,
    fechaAtencion = fechaAtencion,
    estado = EstadoNota.fromApi(estado),
    syncStatus = SyncStatus.fromStorage(syncStatus),
    remoteUpdatedAt = remoteUpdatedAt,
    localUpdatedAt = localUpdatedAt,
    lastSyncError = lastSyncError,
)

/**
 * Convierte una nota remota en fila local ya sincronizada.
 */
fun NotaDto.toSyncedEntity(ownerUsername: String): NotaEntity = NotaEntity(
    id = id,
    ownerUsername = ownerUsername,
    paciente = paciente,
    contenido = contenido,
    fechaAtencion = fechaAtencion,
    estado = EstadoNota.fromApi(estado).name,
    syncStatus = SyncStatus.SYNCED.name,
    remoteUpdatedAt = updatedAt,
    localUpdatedAt = updatedAt.toEpochMillisOrNow(),
    lastSyncError = null,
)

private fun String.toEpochMillisOrNow(): Long =
    runCatching { Instant.parse(this).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
