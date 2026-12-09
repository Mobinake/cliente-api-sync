package com.tufdora.clienteapisync.data.notas

import com.tufdora.clienteapisync.data.local.NotaDao
import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.local.TransactionRunner
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.network.NotasApi
import com.tufdora.clienteapisync.data.network.safeApiCall
import com.tufdora.clienteapisync.data.session.SessionStore
import com.tufdora.clienteapisync.data.sync.SyncScheduler
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Desenlace de una sincronización con el servidor.
 */
sealed interface RefreshResult {
    data class Success(val syncedCount: Int) : RefreshResult
    data object Offline : RefreshResult
    data object Unauthorized : RefreshResult
    data class Error(val message: String) : RefreshResult
}

interface NotasRepository {
    fun observeNotas(ownerUsername: String): Flow<List<Nota>>

    suspend fun refresh(): RefreshResult

    suspend fun getNotaById(id: String): Nota?

    suspend fun createNotaOffline(
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota

    suspend fun updateNotaOffline(
        id: String,
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota?

    suspend fun retryFailedNota(id: String)
}

/**
 * Repositorio offline-first: Room es la fuente de verdad y el servidor solo la refresca.
 */
@Singleton
class OfflineFirstNotasRepository @Inject constructor(
    private val notaDao: NotaDao,
    private val notasApi: NotasApi,
    private val sessionStore: SessionStore,
    private val transactionRunner: TransactionRunner,
    private val syncScheduler: SyncScheduler,
) : NotasRepository {

    override fun observeNotas(ownerUsername: String): Flow<List<Nota>> =
        notaDao.observeByOwner(ownerUsername).map { entities -> entities.map(NotaEntity::toDomain) }

    override suspend fun refresh(): RefreshResult {
        val ownerUsername = sessionStore.session.first()?.username ?: return RefreshResult.Unauthorized

        return when (val result = safeApiCall { notasApi.getNotas() }) {
            is NetworkResult.Success -> {
                val dtos = result.data
                val syncedCount = transactionRunner.runInTransaction {
                    val protectedIds = notaDao.getUnsyncedIds(ownerUsername).toSet()
                    val toUpsert = dtos.filterNot { it.id in protectedIds }
                    notaDao.upsertAll(toUpsert.map { it.toSyncedEntity(ownerUsername) })
                    if (dtos.isEmpty()) {
                        notaDao.deleteAllSynced(ownerUsername)
                    } else {
                        notaDao.deleteSyncedNotIn(ownerUsername, dtos.map { it.id })
                    }
                    toUpsert.size
                }
                RefreshResult.Success(syncedCount)
            }

            is NetworkResult.NetworkError -> RefreshResult.Offline
            NetworkResult.Unauthorized -> RefreshResult.Unauthorized
            is NetworkResult.HttpError -> RefreshResult.Error("Error del servidor (${result.code})")
            is NetworkResult.UnexpectedError -> RefreshResult.Error("Error inesperado al sincronizar")
        }
    }

    override suspend fun getNotaById(id: String): Nota? {
        val ownerUsername = sessionStore.session.first()?.username ?: return null
        return notaDao.getById(id, ownerUsername)?.toDomain()
    }

    override suspend fun createNotaOffline(
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota {
        val ownerUsername = sessionStore.session.first()?.username
            ?: throw IllegalStateException("Sin sesión activa")

        val entity = NotaEntity(
            id = UUID.randomUUID().toString(),
            ownerUsername = ownerUsername,
            paciente = paciente,
            contenido = contenido,
            fechaAtencion = fechaAtencion,
            estado = estado.name,
            syncStatus = SyncStatus.PENDING.name,
            remoteUpdatedAt = null,
            localUpdatedAt = System.currentTimeMillis(),
            lastSyncError = null,
        )
        notaDao.upsert(entity)
        syncScheduler.enqueueSync()
        return entity.toDomain()
    }

    override suspend fun updateNotaOffline(
        id: String,
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota? {
        val ownerUsername = sessionStore.session.first()?.username ?: return null
        val existing = notaDao.getById(id, ownerUsername) ?: return null

        val updated = existing.copy(
            paciente = paciente,
            contenido = contenido,
            fechaAtencion = fechaAtencion,
            estado = estado.name,
            syncStatus = SyncStatus.PENDING.name,
            localUpdatedAt = System.currentTimeMillis(),
            lastSyncError = null,
        )
        notaDao.upsert(updated)
        syncScheduler.enqueueSync()
        return updated.toDomain()
    }

    override suspend fun retryFailedNota(id: String) {
        val ownerUsername = sessionStore.session.first()?.username ?: return
        val existing = notaDao.getById(id, ownerUsername) ?: return
        if (existing.syncStatus == SyncStatus.FAILED.name) {
            notaDao.markPending(id, ownerUsername, System.currentTimeMillis())
            syncScheduler.enqueueSync()
        }
    }
}
