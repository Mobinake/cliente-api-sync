package com.tufdora.clienteapisync.ui.notas

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.tufdora.clienteapisync.MainDispatcherRule
import com.tufdora.clienteapisync.data.FakeAuthRepository
import com.tufdora.clienteapisync.data.FakeNotasRepository
import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.FakeSyncScheduler
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.notas.NotasRepository
import com.tufdora.clienteapisync.data.notas.RefreshResult
import com.tufdora.clienteapisync.data.session.Session
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotasListViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createViewModel(
        sessionStore: FakeSessionStore = FakeSessionStore(
            initialSession = Session(token = "token-abc", username = "demo"),
        ),
        notasRepository: NotasRepository = FakeNotasRepository(),
        authRepository: FakeAuthRepository = FakeAuthRepository(),
        syncScheduler: FakeSyncScheduler = FakeSyncScheduler(),
    ): NotasListViewModel = NotasListViewModel(
        sessionStore = sessionStore,
        notasRepository = notasRepository,
        authRepository = authRepository,
        syncScheduler = syncScheduler,
    )

    @Test
    fun `initial state exposes repository notes and refreshes once`() = runTest {
        val notas = listOf(
            nota(id = "n-2", fecha = "2026-12-02"),
            nota(id = "n-1", fecha = "2026-12-01"),
        )
        val repo = FakeNotasRepository(initialNotas = notas)
        val vm = createViewModel(notasRepository = repo)

        advanceUntilIdle()
        assertEquals(1, repo.refreshCount)

        vm.uiState.test {
            val state = awaitStateWhere { it.notas == notas }
            assertEquals(notas, state.notas)
            assertEquals("http://10.0.2.2:8000/", state.baseUrl)
        }
    }

    @Test
    fun `refresh success moves banner to synced and clears refreshing`() = runTest {
        val repo = FakeNotasRepository(initialNotas = listOf(nota(id = "n-1", fecha = "2026-12-01")))
        repo.nextRefreshResult = RefreshResult.Offline
        val vm = createViewModel(notasRepository = repo)

        vm.uiState.test {
            awaitStateWhere { it.syncState == SyncBannerState.OfflineCached }

            repo.nextRefreshResult = RefreshResult.Success(syncedCount = 1)
            vm.refresh()

            val state = awaitStateWhere {
                it.syncState is SyncBannerState.Synced && !it.isRefreshing
            }
            val synced = state.syncState as SyncBannerState.Synced
            assertNotNull(synced.syncedAtLabel)
            assertFalse(state.isRefreshing)
        }
    }

    @Test
    fun `refresh offline keeps cached notes and flags offline banner`() = runTest {
        val notas = listOf(
            nota(id = "n-2", fecha = "2026-12-02"),
            nota(id = "n-1", fecha = "2026-12-01"),
        )
        val repo = FakeNotasRepository(initialNotas = notas)
        val vm = createViewModel(notasRepository = repo)

        vm.uiState.test {
            awaitStateWhere { it.syncState is SyncBannerState.Synced }

            repo.nextRefreshResult = RefreshResult.Offline
            vm.refresh()

            val state = awaitStateWhere {
                it.syncState == SyncBannerState.OfflineCached && !it.isRefreshing
            }
            assertEquals(notas, state.notas)
        }
    }

    @Test
    fun `refresh unauthorized maps to expired session error`() = runTest {
        val repo = FakeNotasRepository()
        val vm = createViewModel(notasRepository = repo)

        vm.uiState.test {
            awaitStateWhere { it.syncState is SyncBannerState.Synced }

            repo.nextRefreshResult = RefreshResult.Unauthorized
            vm.refresh()

            val state = awaitStateWhere {
                it.syncState == SyncBannerState.Error("Sesión expirada o revocada") && !it.isRefreshing
            }
            assertEquals(SyncBannerState.Error("Sesión expirada o revocada"), state.syncState)
        }
    }

    @Test
    fun `refresh error surfaces server message`() = runTest {
        val repo = FakeNotasRepository()
        val vm = createViewModel(notasRepository = repo)

        vm.uiState.test {
            awaitStateWhere { it.syncState is SyncBannerState.Synced }

            repo.nextRefreshResult = RefreshResult.Error("Error del servidor (500)")
            vm.refresh()

            val state = awaitStateWhere {
                it.syncState == SyncBannerState.Error("Error del servidor (500)") && !it.isRefreshing
            }
            assertEquals(SyncBannerState.Error("Error del servidor (500)"), state.syncState)
        }
    }

    @Test
    fun `refresh ignores reentrant calls while one is in flight`() = runTest {
        val repo = GatedNotasRepository()
        val vm = createViewModel(notasRepository = repo)

        advanceUntilIdle()
        assertEquals(1, repo.refreshCount)

        vm.refresh()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, repo.refreshCount)

        repo.release(RefreshResult.Success(syncedCount = 0))
        advanceUntilIdle()
        assertEquals(1, repo.refreshCount)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, repo.refreshCount)
    }

    @Test
    fun `verifySession success emits confirmation event`() = runTest {
        val auth = FakeAuthRepository().apply {
            nextVerifyResult = NetworkResult.Success("demo")
        }
        val vm = createViewModel(authRepository = auth)

        vm.events.test {
            vm.verifySession()
            assertEquals("Sesión activa confirmada: demo", awaitItem())
        }
    }

    @Test
    fun `null session yields empty notes without collecting repository`() = runTest {
        val store = FakeSessionStore(initialSession = null)
        val repo = CountingNotasRepository(listOf(nota(id = "n-1", fecha = "2026-12-01")))
        val vm = NotasListViewModel(
            sessionStore = store,
            notasRepository = repo,
            authRepository = FakeAuthRepository(),
            syncScheduler = FakeSyncScheduler(),
        )

        vm.uiState.test {
            val state = awaitStateWhere { it.syncState == SyncBannerState.OfflineCached }
            assertTrue(state.notas.isEmpty())
            assertEquals(0, repo.observeCalls)
        }
    }

    @Test
    fun `failed nota without pending does not enqueue sync`() = runTest {
        val failed = nota(id = "n-1", fecha = "2026-12-01").copy(syncStatus = SyncStatus.FAILED)
        val scheduler = FakeSyncScheduler()
        createViewModel(
            notasRepository = FakeNotasRepository(initialNotas = listOf(failed)),
            syncScheduler = scheduler,
        )

        advanceUntilIdle()

        assertEquals(0, scheduler.enqueueCount)
    }

    @Test
    fun `pending nota enqueues sync`() = runTest {
        val pending = nota(id = "n-1", fecha = "2026-12-01").copy(syncStatus = SyncStatus.PENDING)
        val scheduler = FakeSyncScheduler()
        createViewModel(
            notasRepository = FakeNotasRepository(initialNotas = listOf(pending)),
            syncScheduler = scheduler,
        )

        advanceUntilIdle()

        assertEquals(1, scheduler.enqueueCount)
    }
}

private suspend fun ReceiveTurbine<NotasListUiState>.awaitStateWhere(
    predicate: (NotasListUiState) -> Boolean,
): NotasListUiState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

private fun nota(
    id: String,
    fecha: String,
    paciente: String = "Paciente $id",
): Nota = Nota(
    id = id,
    paciente = paciente,
    contenido = "Contenido $id",
    fechaAtencion = fecha,
    estado = EstadoNota.ABIERTA,
    syncStatus = SyncStatus.SYNCED,
    remoteUpdatedAt = fecha,
    localUpdatedAt = 0L,
)

private class GatedNotasRepository : NotasRepository {

    private val gate = CompletableDeferred<RefreshResult>()

    var refreshCount: Int = 0
        private set

    override fun observeNotas(ownerUsername: String): Flow<List<Nota>> = flowOf(emptyList())

    override suspend fun refresh(): RefreshResult {
        refreshCount += 1
        return gate.await()
    }

    fun release(result: RefreshResult) {
        gate.complete(result)
    }

    override suspend fun getNotaById(id: String): Nota? = null

    override suspend fun createNotaOffline(
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota = throw NotImplementedError("createNotaOffline no soportado en GatedNotasRepository")

    override suspend fun updateNotaOffline(
        id: String,
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota? = null

    override suspend fun retryFailedNota(id: String) = Unit
}

private class CountingNotasRepository(
    private val notas: List<Nota>,
) : NotasRepository {

    private val notasFlow = MutableStateFlow(notas)

    var observeCalls: Int = 0
        private set

    override fun observeNotas(ownerUsername: String): Flow<List<Nota>> {
        observeCalls += 1
        return notasFlow
    }

    override suspend fun refresh(): RefreshResult = RefreshResult.Offline

    override suspend fun getNotaById(id: String): Nota? = notasFlow.value.firstOrNull { it.id == id }

    override suspend fun createNotaOffline(
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota = throw NotImplementedError("createNotaOffline no soportado en CountingNotasRepository")

    override suspend fun updateNotaOffline(
        id: String,
        paciente: String,
        contenido: String,
        fechaAtencion: String,
        estado: EstadoNota,
    ): Nota? = null

    override suspend fun retryFailedNota(id: String) = Unit
}
