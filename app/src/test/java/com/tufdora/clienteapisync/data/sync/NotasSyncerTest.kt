package com.tufdora.clienteapisync.data.sync

import com.tufdora.clienteapisync.data.FakeNotaDao
import com.tufdora.clienteapisync.data.FakeNotasApi
import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.network.NotaCreateDto
import com.tufdora.clienteapisync.data.network.NotaDto
import com.tufdora.clienteapisync.data.network.NotaUpdateDto
import com.tufdora.clienteapisync.data.session.Session
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class NotasSyncerTest {

    private val owner = "demo"

    private fun newSyncer(
        dao: FakeNotaDao,
        api: FakeNotasApi,
        sessionStore: FakeSessionStore = FakeSessionStore(initialSession = Session(token = "t", username = owner)),
    ): NotasSyncer = NotasSyncer(
        notaDao = dao,
        notasApi = api,
        sessionStore = sessionStore,
    )

    private fun entity(
        id: String,
        remoteUpdatedAt: String? = null,
        localUpdatedAt: Long = 1L,
        syncStatus: String = "PENDING",
        lastSyncError: String? = null,
    ): NotaEntity = NotaEntity(
        id = id,
        ownerUsername = owner,
        paciente = "paciente-$id",
        contenido = "contenido-$id",
        fechaAtencion = "2026-01-01",
        estado = "ABIERTA",
        syncStatus = syncStatus,
        remoteUpdatedAt = remoteUpdatedAt,
        localUpdatedAt = localUpdatedAt,
        lastSyncError = lastSyncError,
    )

    private fun dto(id: String, updatedAt: String): NotaDto = NotaDto(
        id = id,
        paciente = "paciente-$id",
        contenido = "contenido-$id",
        fechaAtencion = "2026-01-01",
        estado = "ABIERTA",
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody(null)))

    @Test
    fun `nota sin remoteUpdatedAt usa POST y queda SYNCED con el updatedAt de la respuesta`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi().apply {
            remoteUpdatedAt = "2026-03-04T05:06:07Z"
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Completed(1), outcome)
        assertEquals(1, api.createNotaCalls)
        assertEquals(0, api.updateNotaCalls)

        val row = dao.snapshot().single()
        assertEquals("SYNCED", row.syncStatus)
        assertEquals("2026-03-04T05:06:07Z", row.remoteUpdatedAt)
        assertNull(row.lastSyncError)
    }

    @Test
    fun `nota con remoteUpdatedAt usa PATCH y queda SYNCED`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-remota", remoteUpdatedAt = "2026-01-01T00:00:00Z"))
        val api = FakeNotasApi().apply {
            remoteUpdatedAt = "2026-03-04T05:06:07Z"
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Completed(1), outcome)
        assertEquals(1, api.updateNotaCalls)
        assertEquals(0, api.createNotaCalls)

        val row = dao.snapshot().single()
        assertEquals("SYNCED", row.syncStatus)
        assertEquals("2026-03-04T05:06:07Z", row.remoteUpdatedAt)
    }

    @Test
    fun `cola mixta emite un POST y un PATCH en orden localUpdatedAt ASC`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-remota", remoteUpdatedAt = "2026-01-01T00:00:00Z", localUpdatedAt = 10L),
            entity("n-nueva", remoteUpdatedAt = null, localUpdatedAt = 20L),
        )

        val calls = mutableListOf<String>()
        val api = FakeNotasApi().apply {
            createNotaResponder = { request: NotaCreateDto ->
                calls += "POST:${request.id}"
                dto(request.id, "2026-05-05T00:00:00Z")
            }
            updateNotaResponder = { id: String, _: NotaUpdateDto ->
                calls += "PATCH:$id"
                dto(id, "2026-05-05T00:00:00Z")
            }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Completed(2), outcome)
        assertEquals(1, api.createNotaCalls)
        assertEquals(1, api.updateNotaCalls)
        assertEquals(listOf("PATCH:n-remota", "POST:n-nueva"), calls)
        assertTrue(dao.snapshot().all { it.syncStatus == "SYNCED" })
    }

    @Test
    fun `IOException devuelve Retry y la nota sigue PENDING sin lastSyncError`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi().apply {
            createNotaResponder = { throw IOException("sin red") }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Retry, outcome)
        val row = dao.snapshot().single()
        assertEquals("PENDING", row.syncStatus)
        assertNull(row.lastSyncError)
        assertEquals(0, dao.markFailedCalls)
        assertEquals(0, dao.markSyncedCalls)
    }

    @Test
    fun `HTTP 500 devuelve Retry y la nota sigue PENDING`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi().apply {
            createNotaResponder = { throw httpError(500) }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Retry, outcome)
        val row = dao.snapshot().single()
        assertEquals("PENDING", row.syncStatus)
        assertNull(row.lastSyncError)
        assertEquals(0, dao.markFailedCalls)
    }

    @Test
    fun `401 en la primera de tres corta el lote sin marcar FAILED`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-1", localUpdatedAt = 1L),
            entity("n-2", localUpdatedAt = 2L),
            entity("n-3", localUpdatedAt = 3L),
        )
        val api = FakeNotasApi().apply {
            createNotaResponder = { throw httpError(401) }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.SessionExpired, outcome)
        assertEquals(1, api.createNotaCalls)
        assertEquals(0, api.updateNotaCalls)
        assertEquals(0, dao.markFailedCalls)
        assertEquals(0, dao.markSyncedCalls)
        assertTrue(dao.snapshot().all { it.syncStatus == "PENDING" })
    }

    @Test
    fun `422 en la primera de dos marca FAILED y procesa la segunda`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-invalida", localUpdatedAt = 1L),
            entity("n-valida", localUpdatedAt = 2L),
        )
        val api = FakeNotasApi().apply {
            createNotaResponder = { request: NotaCreateDto ->
                if (request.id == "n-invalida") throw httpError(422)
                dto(request.id, "2026-06-06T00:00:00Z")
            }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Completed(1), outcome)
        assertEquals(2, api.createNotaCalls)
        assertEquals(1, dao.markFailedCalls)

        val rows = dao.snapshot().associateBy { it.id }
        assertEquals("FAILED", rows.getValue("n-invalida").syncStatus)
        assertEquals("Error del servidor (422)", rows.getValue("n-invalida").lastSyncError)
        assertEquals("SYNCED", rows.getValue("n-valida").syncStatus)
        assertEquals("2026-06-06T00:00:00Z", rows.getValue("n-valida").remoteUpdatedAt)
    }

    @Test
    fun `edicion concurrente durante el request deja la nota PENDING y devuelve Retry`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-remota", remoteUpdatedAt = "2026-01-01T00:00:00Z", localUpdatedAt = 10L))
        val api = FakeNotasApi().apply {
            updateNotaResponder = { id: String, _: NotaUpdateDto ->
                dao.seed(entity(id, remoteUpdatedAt = "2026-01-01T00:00:00Z", localUpdatedAt = 99L))
                dto(id, "2026-05-05T00:00:00Z")
            }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Retry, outcome)
        assertEquals(1, api.updateNotaCalls)
        assertEquals(1, dao.markSyncedCalls)

        val row = dao.snapshot().single()
        assertEquals("PENDING", row.syncStatus)
        assertEquals(99L, row.localUpdatedAt)
        assertEquals("2026-01-01T00:00:00Z", row.remoteUpdatedAt)
        assertNull(row.lastSyncError)
        assertEquals(listOf("n-remota"), dao.getUnsyncedIds(owner))
    }

    @Test
    fun `HTTP 429 devuelve Retry y la nota sigue PENDING`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi().apply {
            createNotaResponder = { throw httpError(429) }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertEquals(SyncOutcome.Retry, outcome)
        val row = dao.snapshot().single()
        assertEquals("PENDING", row.syncStatus)
        assertNull(row.lastSyncError)
        assertEquals(0, dao.markFailedCalls)
        assertEquals(0, dao.markSyncedCalls)
    }

    @Test
    fun `HTTP 405 marca FAILED con Error del servidor 405 y no devuelve Retry`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi().apply {
            createNotaResponder = { throw httpError(405) }
        }

        val outcome = newSyncer(dao, api).syncPending()

        assertNotEquals(SyncOutcome.Retry, outcome)
        assertEquals(SyncOutcome.Completed(0), outcome)
        assertEquals(1, dao.markFailedCalls)

        val row = dao.snapshot().single()
        assertEquals("FAILED", row.syncStatus)
        assertEquals("Error del servidor (405)", row.lastSyncError)
        assertEquals(0, dao.markSyncedCalls)
    }

    @Test
    fun `sin sesion devuelve SessionExpired sin llamar al API`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-nueva", remoteUpdatedAt = null))
        val api = FakeNotasApi()

        val outcome = newSyncer(dao, api, FakeSessionStore(initialSession = null)).syncPending()

        assertEquals(SyncOutcome.SessionExpired, outcome)
        assertEquals(0, api.createNotaCalls)
        assertEquals(0, api.updateNotaCalls)
        assertEquals(0, dao.pendingByOwnerCalls)
    }
}
