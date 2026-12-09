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
import com.tufdora.clienteapisync.data.sync.SyncScheduler
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import retrofit2.Response
import java.util.UUID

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
    var pendingByOwnerCalls: Int = 0
        private set
    var markSyncedCalls: Int = 0
        private set
    var markFailedCalls: Int = 0
        private set
    var markPendingCalls: Int = 0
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

    override suspend fun getPendingByOwner(ownerUsername: String): List<NotaEntity> {
        pendingByOwnerCalls += 1
        return rows.value
            .filter { it.ownerUsername == ownerUsername && it.syncStatus == "PENDING" }
            .sortedBy { it.localUpdatedAt }
    }

    override suspend fun markSynced(
        id: String,
        ownerUsername: String,
        expectedLocalUpdatedAt: Long,
        remoteUpdatedAt: String,
    ): Int {
        markSyncedCalls += 1
        var updated = 0
        rows.value = rows.value.map { row ->
            if (
                row.id == id &&
                row.ownerUsername == ownerUsername &&
                row.localUpdatedAt == expectedLocalUpdatedAt
            ) {
                updated = 1
                row.copy(
                    syncStatus = "SYNCED",
                    remoteUpdatedAt = remoteUpdatedAt,
                    lastSyncError = null,
                )
            } else {
                row
            }
        }
        return updated
    }

    override suspend fun markFailed(id: String, ownerUsername: String, error: String) {
        markFailedCalls += 1
        updateRow(id, ownerUsername) { row -> row.copy(syncStatus = "FAILED", lastSyncError = error) }
    }

    override suspend fun markPending(id: String, ownerUsername: String, localUpdatedAt: Long) {
        markPendingCalls += 1
        updateRow(id, ownerUsername) { row ->
            row.copy(syncStatus = "PENDING", lastSyncError = null, localUpdatedAt = localUpdatedAt)
        }
    }

    suspend fun seed(vararg entities: NotaEntity) {
        merge(entities.toList())
    }

    suspend fun snapshot(): List<NotaEntity> = rows.value.sortedWith(order)

    private fun updateRow(id: String, ownerUsername: String, transform: (NotaEntity) -> NotaEntity) {
        rows.value = rows.value.map { row ->
            if (row.id == id && row.ownerUsername == ownerUsername) transform(row) else row
        }
    }

    private fun merge(entities: List<NotaEntity>) {
        if (entities.isEmpty()) return
        val merged = rows.value.associateBy { it.id }.toMutableMap()
        entities.forEach { merged[it.id] = it }
        rows.value = merged.values.toList()
    }
}

/**
 * [NotasApi] fake: `getNotas` delega en [responder] y `createNota`/`updateNota` en sus responders.
 */
class FakeNotasApi(
    var responder: suspend () -> List<NotaDto> = { emptyList() },
) : NotasApi {

    var getNotasCalls: Int = 0
        private set
    var createNotaCalls: Int = 0
        private set
    var updateNotaCalls: Int = 0
        private set

    val createRequests: MutableList<NotaCreateDto> = mutableListOf()
    val updateRequests: MutableList<Pair<String, NotaUpdateDto>> = mutableListOf()

    var remoteUpdatedAt: String = "2026-01-01T00:00:00Z"

    var createNotaResponder: suspend (NotaCreateDto) -> NotaDto = { request ->
        NotaDto(
            id = request.id,
            paciente = request.paciente,
            contenido = request.contenido,
            fechaAtencion = request.fechaAtencion,
            estado = request.estado,
            createdAt = remoteUpdatedAt,
            updatedAt = remoteUpdatedAt,
        )
    }

    var updateNotaResponder: suspend (String, NotaUpdateDto) -> NotaDto = { id, request ->
        NotaDto(
            id = id,
            paciente = request.paciente.orEmpty(),
            contenido = request.contenido.orEmpty(),
            fechaAtencion = request.fechaAtencion.orEmpty(),
            estado = request.estado.orEmpty(),
            createdAt = remoteUpdatedAt,
            updatedAt = remoteUpdatedAt,
        )
    }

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

    override suspend fun createNota(request: NotaCreateDto): NotaDto {
        createNotaCalls += 1
        createRequests += request
        return createNotaResponder(request)
    }

    override suspend fun updateNota(id: String, request: NotaUpdateDto): NotaDto {
        updateNotaCalls += 1
        updateRequests += id to request
        return updateNotaResponder(id, request)
    }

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
 * [SyncScheduler] que solo cuenta encolados.
 */
class FakeSyncScheduler : SyncScheduler {

    var enqueueCount: Int = 0
        private set

    override fun enqueueSync() {
        enqueueCount += 1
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
    var createCalls: Int = 0
        private set
    var updateCalls: Int = 0
        private set
    var lastUpdateId: String? = null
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

    override suspend fun getNotaById(id: String): Nota? = notas.value.firstOrNull { it.id == id }

    override suspend fun createNotaOffline(
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota {
        createCalls += 1
        val nota = Nota(
            id = UUID.randomUUID().toString(),
            paciente = paciente,
            contenido = contenido,
            fechaAtencion = fechaAtencion,
            estado = estado,
            syncStatus = SyncStatus.PENDING,
            remoteUpdatedAt = null,
            localUpdatedAt = 0L,
        )
        notas.value = notas.value + nota
        return nota
    }

    override suspend fun updateNotaOffline(
        id: String,
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota? {
        updateCalls += 1
        lastUpdateId = id
        val existing = notas.value.firstOrNull { it.id == id } ?: return null
        val updated = existing.copy(
            paciente = paciente,
            contenido = contenido,
            fechaAtencion = fechaAtencion,
            estado = estado,
            syncStatus = SyncStatus.PENDING,
            lastSyncError = null,
        )
        notas.value = notas.value.map { if (it.id == id) updated else it }
        return updated
    }

    override suspend fun retryFailedNota(id: String) {
        notas.value = notas.value.map { nota ->
            if (nota.id == id && nota.syncStatus == SyncStatus.FAILED) {
                nota.copy(syncStatus = SyncStatus.PENDING, lastSyncError = null)
            } else {
                nota
            }
        }
    }
}
