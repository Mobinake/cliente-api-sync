package com.tufdora.clienteapisync.data.notas

import com.tufdora.clienteapisync.data.FakeNotaDao
import com.tufdora.clienteapisync.data.FakeNotasApi
import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.ImmediateTransactionRunner
import com.tufdora.clienteapisync.data.local.NotaEntity
import com.tufdora.clienteapisync.data.network.NotaDto
import com.tufdora.clienteapisync.data.session.Session
import com.tufdora.clienteapisync.model.SyncStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class OfflineFirstNotasRepositoryTest {

    private val owner = "demo"

    private fun newRepository(
        dao: FakeNotaDao,
        api: FakeNotasApi,
    ): NotasRepository = OfflineFirstNotasRepository(
        notaDao = dao,
        notasApi = api,
        sessionStore = FakeSessionStore(initialSession = Session(token = "t", username = owner)),
        transactionRunner = ImmediateTransactionRunner(),
    )

    private fun dto(
        id: String,
        fechaAtencion: String = "2026-01-01",
        updatedAt: String = "2026-01-01T00:00:00Z",
        contenido: String = "remoto-$id",
        estado: String = "ABIERTA",
    ): NotaDto = NotaDto(
        id = id,
        paciente = "paciente-$id",
        contenido = contenido,
        fechaAtencion = fechaAtencion,
        estado = estado,
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )

    private fun entity(
        id: String,
        ownerUsername: String = owner,
        syncStatus: String = "SYNCED",
        fechaAtencion: String = "2026-01-01",
        remoteUpdatedAt: String? = "2026-01-01T00:00:00Z",
        localUpdatedAt: Long = 1L,
        contenido: String = "local-$id",
        lastSyncError: String? = null,
    ): NotaEntity = NotaEntity(
        id = id,
        ownerUsername = ownerUsername,
        paciente = "paciente-$id",
        contenido = contenido,
        fechaAtencion = fechaAtencion,
        estado = "ABIERTA",
        syncStatus = syncStatus,
        remoteUpdatedAt = remoteUpdatedAt,
        localUpdatedAt = localUpdatedAt,
        lastSyncError = lastSyncError,
    )

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody(null)))

    @Test
    fun `refresh exitoso upserta SYNCED y emite ordenado por fecha y updatedAt`() = runTest {
        val dao = FakeNotaDao()
        val api = FakeNotasApi.returning(
            dto("n-vieja", fechaAtencion = "2026-01-01", updatedAt = "2026-01-01T08:00:00Z"),
            dto("n-fecha-igual-vieja", fechaAtencion = "2026-01-02", updatedAt = "2026-01-02T08:00:00Z"),
            dto("n-fecha-igual-nueva", fechaAtencion = "2026-01-02", updatedAt = "2026-01-02T09:00:00Z"),
        )
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Success(3), repo.refresh())

        val notas = repo.observeNotas(owner).first()
        assertEquals(
            listOf("n-fecha-igual-nueva", "n-fecha-igual-vieja", "n-vieja"),
            notas.map { it.id },
        )
        assertTrue(notas.all { it.syncStatus == SyncStatus.SYNCED })
        assertEquals("2026-01-02T09:00:00Z", notas.first().remoteUpdatedAt)
        assertEquals(3, dao.snapshot().size)
    }

    @Test
    fun `refresh no pisa filas PENDING ni FAILED del mismo id`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-pendiente", syncStatus = "PENDING", remoteUpdatedAt = null, contenido = "local pendiente"),
            entity(
                "n-fallida",
                syncStatus = "FAILED",
                remoteUpdatedAt = null,
                contenido = "local fallida",
                lastSyncError = "boom",
            ),
            entity("n-sincronizada", contenido = "local sincronizada"),
        )
        val api = FakeNotasApi.returning(
            dto("n-pendiente"),
            dto("n-fallida"),
            dto("n-sincronizada"),
        )
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Success(1), repo.refresh())

        val rows = dao.snapshot().associateBy { it.id }
        assertEquals("local pendiente", rows.getValue("n-pendiente").contenido)
        assertEquals("PENDING", rows.getValue("n-pendiente").syncStatus)
        assertNull(rows.getValue("n-pendiente").lastSyncError)

        assertEquals("local fallida", rows.getValue("n-fallida").contenido)
        assertEquals("FAILED", rows.getValue("n-fallida").syncStatus)
        assertEquals("boom", rows.getValue("n-fallida").lastSyncError)

        assertEquals("remoto-n-sincronizada", rows.getValue("n-sincronizada").contenido)
        assertEquals("SYNCED", rows.getValue("n-sincronizada").syncStatus)
    }

    @Test
    fun `refresh poda SYNCED ausentes y no toca PENDING`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-a"),
            entity("n-b"),
            entity("n-pendiente", syncStatus = "PENDING", remoteUpdatedAt = null),
        )
        val api = FakeNotasApi.returning(dto("n-a"))
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Success(1), repo.refresh())
        assertEquals(setOf("n-a", "n-pendiente"), dao.snapshot().map { it.id }.toSet())
        assertEquals(listOf("n-a", "n-pendiente"), repo.observeNotas(owner).first().map { it.id })

        api.responder = { emptyList() }

        assertEquals(RefreshResult.Success(0), repo.refresh())
        assertEquals(listOf("n-pendiente"), dao.snapshot().map { it.id })
        assertEquals(1, dao.deleteAllSyncedCalls)
    }

    @Test
    fun `IOException devuelve Offline y deja la cache intacta`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-a"))
        val api = FakeNotasApi { throw IOException("boom") }
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Offline, repo.refresh())
        assertEquals(listOf("n-a"), dao.snapshot().map { it.id })
        assertEquals("local-n-a", dao.snapshot().single().contenido)
    }

    @Test
    fun `401 devuelve Unauthorized y deja la cache intacta`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-a"))
        val api = FakeNotasApi { throw httpError(401) }
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Unauthorized, repo.refresh())
        assertEquals(listOf("n-a"), dao.snapshot().map { it.id })
    }

    @Test
    fun `500 devuelve Error con el codigo y deja la cache intacta`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(entity("n-a"))
        val api = FakeNotasApi { throw httpError(500) }
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Error("Error del servidor (500)"), repo.refresh())
        assertEquals(listOf("n-a"), dao.snapshot().map { it.id })
    }

    @Test
    fun `refresh de demo no lee ni poda filas de otro owner`() = runTest {
        val dao = FakeNotaDao()
        dao.seed(
            entity("n-propia", ownerUsername = "demo"),
            entity("n-propia-pendiente", ownerUsername = "demo", syncStatus = "PENDING", remoteUpdatedAt = null),
            entity("n-ajena", ownerUsername = "otro"),
        )
        val api = FakeNotasApi.returning()
        val repo = newRepository(dao, api)

        assertEquals(RefreshResult.Success(0), repo.refresh())

        val visibles = repo.observeNotas("demo").first()
        assertEquals(listOf("n-propia-pendiente"), visibles.map { it.id })
        assertTrue(visibles.none { it.id == "n-ajena" })
        assertEquals(setOf("n-propia-pendiente", "n-ajena"), dao.snapshot().map { it.id }.toSet())

        dao.deleteAllSynced("demo")
        assertEquals(setOf("n-propia-pendiente", "n-ajena"), dao.snapshot().map { it.id }.toSet())
        assertEquals(listOf("n-ajena"), repo.observeNotas("otro").first().map { it.id })
    }
}
