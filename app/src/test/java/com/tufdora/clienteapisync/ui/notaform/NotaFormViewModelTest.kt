package com.tufdora.clienteapisync.ui.notaform

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.tufdora.clienteapisync.MainDispatcherRule
import com.tufdora.clienteapisync.data.FakeNotasRepository
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotaFormViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createViewModel(
        repository: FakeNotasRepository = FakeNotasRepository(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): NotaFormViewModel = NotaFormViewModel(repository, savedStateHandle)

    private fun fillValidForm(viewModel: NotaFormViewModel) {
        viewModel.onPacienteChange("Rocco")
        viewModel.onContenidoChange("Control")
        viewModel.onFechaChange("2026-02-03")
    }

    @Test
    fun `empty form blocks save and validates each field`() = runTest {
        val viewModel = createViewModel()

        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onPacienteChange("")
        viewModel.onContenidoChange("")
        viewModel.onFechaChange("")

        val emptyState = viewModel.uiState.value
        assertFalse(emptyState.canSave)
        assertNotNull(emptyState.pacienteError)
        assertNotNull(emptyState.contenidoError)
        assertNotNull(emptyState.fechaError)

        fillValidForm(viewModel)

        val validState = viewModel.uiState.value
        assertTrue(validState.canSave)
        assertNull(validState.pacienteError)
        assertNull(validState.contenidoError)
        assertNull(validState.fechaError)
    }

    @Test
    fun `length limits flag paciente and contenido errors`() = runTest {
        val viewModel = createViewModel()
        fillValidForm(viewModel)

        viewModel.onPacienteChange("a".repeat(121))

        assertNotNull(viewModel.uiState.value.pacienteError)
        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onPacienteChange("Rocco")
        viewModel.onContenidoChange("a".repeat(2001))

        assertNotNull(viewModel.uiState.value.contenidoError)
        assertFalse(viewModel.uiState.value.canSave)
    }

    @Test
    fun `invalid dates flag fecha error and block save`() = runTest {
        val viewModel = createViewModel()
        fillValidForm(viewModel)

        viewModel.onFechaChange("03/02/2026")

        assertNotNull(viewModel.uiState.value.fechaError)
        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onFechaChange("2026-13-40")

        assertNotNull(viewModel.uiState.value.fechaError)
        assertFalse(viewModel.uiState.value.canSave)
    }

    @Test
    fun `edit mode loads existing nota and clears loading`() = runTest {
        val existing = nota("n-1")
        val repository = FakeNotasRepository(listOf(existing))
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("notaId" to "n-1")),
        )

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isEditing)
        assertFalse(state.isLoading)
        assertEquals("n-1", state.notaId)
        assertEquals(existing.paciente, state.paciente)
        assertEquals(existing.contenido, state.contenido)
        assertEquals(existing.fechaAtencion, state.fechaAtencion)
        assertEquals(existing.estado, state.estado)
        assertTrue(state.canSave)
    }

    @Test
    fun `save in create mode calls createNotaOffline once`() = runTest {
        val repository = FakeNotasRepository()
        val viewModel = createViewModel(repository = repository)
        fillValidForm(viewModel)

        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, repository.createCalls)
        assertEquals(0, repository.updateCalls)
        assertTrue(state.saved)
        assertFalse(state.isSaving)
    }

    @Test
    fun `save in edit mode calls updateNotaOffline with nota id`() = runTest {
        val repository = FakeNotasRepository(listOf(nota("n-1")))
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("notaId" to "n-1")),
        )
        advanceUntilIdle()

        viewModel.onContenidoChange("Control actualizado")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.updateCalls)
        assertEquals(0, repository.createCalls)
        assertEquals("n-1", repository.lastUpdateId)
        assertTrue(viewModel.uiState.value.saved)
    }

    @Test
    fun `draft survives recreation with the same SavedStateHandle`() = runTest {
        val savedStateHandle = SavedStateHandle()
        val repository = FakeNotasRepository()
        val first = createViewModel(repository = repository, savedStateHandle = savedStateHandle)
        fillValidForm(first)
        first.onEstadoChange(EstadoNota.CERRADA)

        val recreated = createViewModel(repository = repository, savedStateHandle = savedStateHandle)
        val state = recreated.uiState.value

        assertEquals("Rocco", state.paciente)
        assertEquals("Control", state.contenido)
        assertEquals("2026-02-03", state.fechaAtencion)
        assertEquals(EstadoNota.CERRADA, state.estado)
        assertTrue(state.canSave)
    }

    @Test
    fun `edit mode recreation keeps persisted draft over repository nota`() = runTest {
        val existing = nota("n-1")
        val repository = FakeNotasRepository(listOf(existing))
        val savedStateHandle = SavedStateHandle(mapOf("notaId" to "n-1"))
        val first = createViewModel(repository = repository, savedStateHandle = savedStateHandle)
        advanceUntilIdle()
        first.onContenidoChange("Control editado sin guardar")

        val recreated = createViewModel(repository = repository, savedStateHandle = savedStateHandle)
        advanceUntilIdle()

        val state = recreated.uiState.value
        assertTrue(state.isEditing)
        assertFalse(state.isLoading)
        assertEquals("n-1", state.notaId)
        assertEquals(existing.paciente, state.paciente)
        assertEquals("Control editado sin guardar", state.contenido)
        assertEquals(existing.fechaAtencion, state.fechaAtencion)
        assertTrue(state.canSave)
    }

    @Test
    fun `save in edit mode fails when nota no longer exists`() = runTest {
        val repository = FakeNotasRepository(listOf(nota("n-1")))
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("notaId" to "n-1")),
        )
        advanceUntilIdle()
        repository.emit(emptyList())
        viewModel.onContenidoChange("Control actualizado")

        viewModel.events.test {
            viewModel.save()
            assertEquals("No se pudo guardar la nota", awaitItem())
        }
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.saved)
        assertFalse(viewModel.uiState.value.isSaving)
    }

    private fun nota(id: String): Nota = Nota(
        id = id,
        paciente = "Rocco",
        contenido = "Control inicial",
        fechaAtencion = "2026-01-15",
        estado = EstadoNota.ABIERTA,
        syncStatus = SyncStatus.SYNCED,
        remoteUpdatedAt = "2026-01-15",
        localUpdatedAt = 0L,
    )
}
