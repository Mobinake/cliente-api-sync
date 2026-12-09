package com.tufdora.clienteapisync.data.sync

import com.tufdora.clienteapisync.data.local.NotaDao
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.network.NotaCreateDto
import com.tufdora.clienteapisync.data.network.NotaUpdateDto
import com.tufdora.clienteapisync.data.network.NotasApi
import com.tufdora.clienteapisync.data.network.safeApiCall
import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Desenlace de una corrida de la cola de sincronización.
 */
sealed interface SyncOutcome {
    data class Completed(val syncedCount: Int) : SyncOutcome
    data object Retry : SyncOutcome
    data object SessionExpired : SyncOutcome
}

/**
 * Empuja las notas PENDING al servidor en orden de antigüedad local.
 */
class NotasSyncer @Inject constructor(
    private val notaDao: NotaDao,
    private val notasApi: NotasApi,
    private val sessionStore: SessionStore,
) {

    suspend fun syncPending(): SyncOutcome {
        val ownerUsername = sessionStore.session.first()?.username ?: return SyncOutcome.SessionExpired

        var syncedCount = 0
        var huboConflicto = false
        for (entity in notaDao.getPendingByOwner(ownerUsername)) {
            val result = if (entity.remoteUpdatedAt == null) {
                safeApiCall {
                    notasApi.createNota(
                        NotaCreateDto(
                            id = entity.id,
                            paciente = entity.paciente,
                            contenido = entity.contenido,
                            fechaAtencion = entity.fechaAtencion,
                            estado = entity.estado,
                        ),
                    )
                }
            } else {
                safeApiCall {
                    notasApi.updateNota(
                        entity.id,
                        NotaUpdateDto(
                            paciente = entity.paciente,
                            contenido = entity.contenido,
                            fechaAtencion = entity.fechaAtencion,
                            estado = entity.estado,
                        ),
                    )
                }
            }

            when (result) {
                is NetworkResult.Success -> {
                    val updated = notaDao.markSynced(
                        id = entity.id,
                        ownerUsername = ownerUsername,
                        expectedLocalUpdatedAt = entity.localUpdatedAt,
                        remoteUpdatedAt = result.data.updatedAt,
                    )
                    if (updated == 1) {
                        syncedCount += 1
                    } else {
                        huboConflicto = true
                    }
                }

                NetworkResult.Unauthorized -> return SyncOutcome.SessionExpired

                is NetworkResult.HttpError ->
                    if (result.code in 400..499 && result.code != 408 && result.code != 429) {
                        notaDao.markFailed(entity.id, ownerUsername, "Error del servidor (${result.code})")
                    } else {
                        return SyncOutcome.Retry
                    }

                is NetworkResult.NetworkError -> return SyncOutcome.Retry
                is NetworkResult.UnexpectedError -> return SyncOutcome.Retry
            }
        }

        return if (huboConflicto) SyncOutcome.Retry else SyncOutcome.Completed(syncedCount)
    }
}
