package com.tufdora.clienteapisync.data

import com.tufdora.clienteapisync.data.local.NotaDao
import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.local.TransactionRunner
import com.tufdora.clienteapisync.data.network.LoginRequest
import com.tufdora.clienteapisync.data.network.LoginResponse
import com.tufdora.clienteapisync.data.network.MeResponse
import com.tufdora.clienteapisync.data.network.NotaCreateDto
import com.tufdora.clienteapisync.data.network.NotaDto
import com.tufdora.clienteapisync.data.network.NotaUpdateDto
import com.tufdora.clienteapisync.data.network.NotasApi
import com.tufdora.clienteapisync.data.notas.NotasRepository
import com.tufdora.clienteapisync.data.notas.RefreshResult
import com.tufdora.clienteapisync.model.Nota
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import retrofit2.Response

/**
 * [NotaDao] en memoria con la semántica SQL de la interfaz real.
 */
class FakeNotaDao : NotaDao {

    private val rows = MutableStateFlow<List<NotaEntity>>(emptyList())

    private val order: Comparator<NotaEntity> =
        compareByDescending<NotaEntity> { it.fechaAtencion }
            .thenByDescending { it.remoteUpdatedAt ?: "" }
            .thenByDescending { it.localUpdatedAt }

    var upsertAllCalls: Int = 0
        private set
    var upsertCalls: Int = 0
        private set
    var deleteSyncedNotInCalls: Int = 0
        private set
    var deleteAllSyncedCalls: Int = 0
        private set

    override fun observeByOwner(ownerUsername: String): Flow<List<NotaEntity>> =
        rows.map { all -> all.filter { it.ownerUsername == ownerUsername }.sortedWith(order) }

    override suspend fun getById(id: String, ownerUsername: String): NotaEntity? =
        rows.value.firstOrNull { it.id == id && it.ownerUsername == ownerUsername }

    override suspend fun getUnsyncedIds(ownerUsername: String): List<String> =
        rows.value
            .filter { it.ownerUsername == ownerUsername && it.syncStatus != "SYNCED" }
            .map { it.id }

    override suspend fun upsertAll(entities: List<NotaEntity>) {
        upsertAllCalls += 1
        merge(entities)
    }

    override suspend fun upsert(entity: NotaEntity) {
        upsertCalls += 1
        merge(listOf(entity))
    }

    override suspend fun deleteSyncedNotIn(ownerUsername: String, keepIds: List<String>) {
        deleteSyncedNotInCalls += 1
        val keep = keepIds.toSet()
        rows.value = rows.value.filterNot { row ->
            row.ownerUsername == ownerUsername && row.syncStatus == "SYNCED" && row.id !in keep
        }
    }

    override suspend fun deleteAllSynced(ownerUsername: String) {
        deleteAllSyncedCalls += 1
        rows.value = rows.value.filterNot { it.ownerUsername == ownerUsername && it.syncStatus == "SYNCED" }
    }

    suspend fun seed(vararg entities: NotaEntity) {
        merge(entities.toList())
    }

    suspend fun snapshot(): List<NotaEntity> = rows.value.sortedWith(order)

    private fun merge(entities: List<NotaEntity>) {
        if (entities.isEmpty()) return
        val merged = rows.value.associateBy { it.id }.toMutableMap()
        entities.forEach { merged[it.id] = it }
        rows.value = merged.values.toList()
    }
}

/**
 * [NotasApi] cuyo `getNotas` delega en [responder]; el resto no se usa.
 */
class FakeNotasApi(
    var responder: suspend () -> List<NotaDto> = { emptyList() },
) : NotasApi {

    var getNotasCalls: Int = 0
        private set

    override suspend fun getNotas(): List<NotaDto> {
        getNotasCalls += 1
        return responder()
    }

    override suspend fun login(request: LoginRequest): LoginResponse =
        throw NotImplementedError("login no soportado en FakeNotasApi")

    override suspend fun me(): MeResponse =
        throw NotImplementedError("me no soportado en FakeNotasApi")

    override suspend fun logout(): Response<Unit> =
        throw NotImplementedError("logout no soportado en FakeNotasApi")

    override suspend fun createNota(request: NotaCreateDto): NotaDto =
        throw NotImplementedError("createNota no soportado en FakeNotasApi")

    override suspend fun updateNota(id: String, request: NotaUpdateDto): NotaDto =
        throw NotImplementedError("updateNota no soportado en FakeNotasApi")

    companion object {
        fun returning(vararg dtos: NotaDto): FakeNotasApi = FakeNotasApi { dtos.toList() }
    }
}

/**
 * [TransactionRunner] que ejecuta el bloque en el acto.
 */
class ImmediateTransactionRunner : TransactionRunner {

    var transactionCount: Int = 0
        private set

    override suspend fun <R> runInTransaction(block: suspend () -> R): R {
        transactionCount += 1
        return block()
    }
}

/**
 * [NotasRepository] fake con notas emitidas y refresh controlado para tests de ViewModel.
 */
class FakeNotasRepository(
    initialNotas: List<Nota> = emptyList(),
) : NotasRepository {

    private val notas = MutableStateFlow(initialNotas)

    var nextRefreshResult: RefreshResult = RefreshResult.Success(initialNotas.size)
    var refreshCount: Int = 0
        private set
    val refreshResults: MutableList<RefreshResult> = mutableListOf()

    override fun observeNotas(ownerUsername: String): Flow<List<Nota>> = notas

    override suspend fun refresh(): RefreshResult {
        refreshCount += 1
        val result = nextRefreshResult
        refreshResults += result
        return result
    }

    fun emit(nuevas: List<Nota>) {
        notas.value = nuevas
    }
}
