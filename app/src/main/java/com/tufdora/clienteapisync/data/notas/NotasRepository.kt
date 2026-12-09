package com.tufdora.clienteapisync.data.notas

import com.tufdora.clienteapisync.data.local.NotaDao
import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.local.TransactionRunner
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.network.NotasApi
import com.tufdora.clienteapisync.data.network.safeApiCall
import com.tufdora.clienteapisync.data.session.SessionStore
import com.tufdora.clienteapisync.model.Nota
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
}
