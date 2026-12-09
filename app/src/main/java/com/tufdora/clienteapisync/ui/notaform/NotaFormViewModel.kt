package com.tufdora.clienteapisync.ui.notaform

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tufdora.clienteapisync.data.notas.NotasRepository
import com.tufdora.clienteapisync.model.EstadoNota
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Estado del formulario de alta o edición de una nota.
 */
data class NotaFormUiState(
    val notaId: String = "",
    val paciente: String = "",
    val contenido: String = "",
    val fechaAtencion: String = "",
    val estado: EstadoNota = EstadoNota.ABIERTA,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isLoading: Boolean = false,
    val pacienteError: String? = null,
    val contenidoError: String? = null,
    val fechaError: String? = null,
    val canSave: Boolean = false,
    val saved: Boolean = false,
)

/**
 * ViewModel del formulario de nota; el borrador vive en [SavedStateHandle].
 */
@HiltViewModel
class NotaFormViewModel @Inject constructor(
    private val notasRepository: NotasRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val notaId: String = savedStateHandle[KEY_NOTA_ID] ?: ""

    private val hasPersistedDraft: Boolean = savedStateHandle.contains(KEY_PACIENTE)

    private val stateFlow = MutableStateFlow(
        NotaFormUiState(
            notaId = notaId,
            paciente = savedStateHandle[KEY_PACIENTE] ?: "",
            contenido = savedStateHandle[KEY_CONTENIDO] ?: "",
            fechaAtencion = savedStateHandle[KEY_FECHA] ?: "",
            estado = savedStateHandle.get<String>(KEY_ESTADO)
                ?.let { raw -> EstadoNota.entries.firstOrNull { it.name == raw } }
                ?: EstadoNota.ABIERTA,
            isEditing = notaId.isNotEmpty(),
            isLoading = notaId.isNotEmpty() && !hasPersistedDraft,
        ),
    )

    val uiState: StateFlow<NotaFormUiState> = stateFlow.asStateFlow()

    private val eventsChannel = Channel<String>(Channel.BUFFERED)

    val events: Flow<String> = eventsChannel.receiveAsFlow()

    init {
        stateFlow.update { it.copy(canSave = it.isValid()) }
        if (notaId.isNotEmpty() && !hasPersistedDraft) {
            loadNota(notaId)
        }
    }

    fun onPacienteChange(value: String) {
        savedStateHandle[KEY_PACIENTE] = value
        stateFlow.update { it.copy(paciente = value).validated() }
    }

    fun onContenidoChange(value: String) {
        savedStateHandle[KEY_CONTENIDO] = value
        stateFlow.update { it.copy(contenido = value).validated() }
    }

    fun onFechaChange(value: String) {
        savedStateHandle[KEY_FECHA] = value
        stateFlow.update { it.copy(fechaAtencion = value).validated() }
    }

    fun onEstadoChange(value: EstadoNota) {
        savedStateHandle[KEY_ESTADO] = value.name
        stateFlow.update { it.copy(estado = value) }
    }

    fun save() {
        val current = stateFlow.value
        if (current.isSaving) return

        val validated = current.validated()
        if (!validated.canSave) {
            stateFlow.value = validated
            return
        }

        stateFlow.value = validated.copy(isSaving = true, canSave = false)
        viewModelScope.launch {
            try {
                if (validated.isEditing) {
                    val updated = notasRepository.updateNotaOffline(
                        id = validated.notaId,
                        paciente = validated.paciente,
                        contenido = validated.contenido,
                        fechaAtencion = validated.fechaAtencion,
                        estado = validated.estado,
                    )
                    if (updated == null) {
                        stateFlow.update { it.copy(isSaving = false, canSave = it.isValid()) }
                        eventsChannel.send(SAVE_ERROR)
                        return@launch
                    }
                } else {
                    notasRepository.createNotaOffline(
                        paciente = validated.paciente,
                        contenido = validated.contenido,
                        fechaAtencion = validated.fechaAtencion,
                        estado = validated.estado,
                    )
                }
                stateFlow.update { it.copy(isSaving = false, saved = true) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                stateFlow.update { it.copy(isSaving = false, canSave = it.isValid()) }
                eventsChannel.send(SAVE_ERROR)
            }
        }
    }

    private fun loadNota(id: String) {
        viewModelScope.launch {
            val nota = notasRepository.getNotaById(id)
            if (nota == null) {
                stateFlow.update { it.copy(isLoading = false) }
                eventsChannel.send("No se encontró la nota")
                return@launch
            }
            savedStateHandle[KEY_PACIENTE] = nota.paciente
            savedStateHandle[KEY_CONTENIDO] = nota.contenido
            savedStateHandle[KEY_FECHA] = nota.fechaAtencion
            savedStateHandle[KEY_ESTADO] = nota.estado.name
            stateFlow.update { current ->
                val loaded = current.copy(
                    paciente = nota.paciente,
                    contenido = nota.contenido,
                    fechaAtencion = nota.fechaAtencion,
                    estado = nota.estado,
                    isLoading = false,
                )
                loaded.copy(canSave = loaded.isValid())
            }
        }
    }

    private fun NotaFormUiState.validated(): NotaFormUiState {
        val pacienteError = validatePaciente(paciente)
        val contenidoError = validateContenido(contenido)
        val fechaError = validateFecha(fechaAtencion)
        return copy(
            pacienteError = pacienteError,
            contenidoError = contenidoError,
            fechaError = fechaError,
            canSave = pacienteError == null &&
                contenidoError == null &&
                fechaError == null &&
                !isSaving,
        )
    }

    private fun NotaFormUiState.isValid(): Boolean =
        validatePaciente(paciente) == null &&
            validateContenido(contenido) == null &&
            validateFecha(fechaAtencion) == null

    private fun validatePaciente(value: String): String? = when {
        value.isBlank() -> "Ingresá el paciente"
        value.length > PACIENTE_MAX -> "Máximo 120 caracteres"
        else -> null
    }

    private fun validateContenido(value: String): String? = when {
        value.isBlank() -> "Ingresá el contenido de la atención"
        value.length > CONTENIDO_MAX -> "Máximo 2000 caracteres"
        else -> null
    }

    private fun validateFecha(value: String): String? = try {
        if (value.isBlank()) {
            "Usá el formato AAAA-MM-DD"
        } else {
            LocalDate.parse(value)
            null
        }
    } catch (error: DateTimeParseException) {
        "Usá el formato AAAA-MM-DD"
    }

    private companion object {
        const val KEY_NOTA_ID = "notaId"
        const val KEY_PACIENTE = "paciente"
        const val KEY_CONTENIDO = "contenido"
        const val KEY_FECHA = "fecha"
        const val KEY_ESTADO = "estado"
        const val SAVE_ERROR = "No se pudo guardar la nota"
        const val PACIENTE_MAX = 120
        const val CONTENIDO_MAX = 2000
    }
}
