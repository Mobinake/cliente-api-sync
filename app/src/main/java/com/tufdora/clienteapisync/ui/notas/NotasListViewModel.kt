package com.tufdora.clienteapisync.ui.notas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tufdora.clienteapisync.BuildConfig
import com.tufdora.clienteapisync.data.auth.AuthRepository
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.notas.NotasRepository
import com.tufdora.clienteapisync.data.notas.RefreshResult
import com.tufdora.clienteapisync.data.session.SessionStore
import com.tufdora.clienteapisync.data.sync.SyncScheduler
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Estado del banner superior que resume la última sincronización.
 */
sealed interface SyncBannerState {
    data object Loading : SyncBannerState
    data class Synced(val syncedAtLabel: String?) : SyncBannerState
    data object OfflineCached : SyncBannerState
    data class Error(val message: String) : SyncBannerState
}

data class NotasListUiState(
    val notas: List<Nota> = emptyList(),
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val isRefreshing: Boolean = false,
    val syncState: SyncBannerState = SyncBannerState.Loading,
    val isSessionBusy: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotasListViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val notasRepository: NotasRepository,
    private val authRepository: AuthRepository,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val isRefreshingFlow = MutableStateFlow(false)
    private val syncStateFlow = MutableStateFlow<SyncBannerState>(SyncBannerState.Loading)
    private val isSessionBusyFlow = MutableStateFlow(false)

    private val eventsChannel = Channel<String>(Channel.BUFFERED)

    val events: Flow<String> = eventsChannel.receiveAsFlow()

    val uiState: StateFlow<NotasListUiState> = combine(
        sessionStore.session.flatMapLatest { session ->
            if (session == null) {
                flowOf(emptyList<Nota>())
            } else {
                notasRepository.observeNotas(session.username)
            }
        },
        sessionStore.baseUrl,
        isRefreshingFlow,
        syncStateFlow,
        isSessionBusyFlow,
    ) { notas, baseUrl, isRefreshing, syncState, isSessionBusy ->
        NotasListUiState(
            notas = notas,
            baseUrl = baseUrl,
            isRefreshing = isRefreshing,
            syncState = syncState,
            isSessionBusy = isSessionBusy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = NotasListUiState(),
    )

    init {
        refresh()
        enqueueSyncIfPending()
    }

    fun retryFailed(id: String) {
        viewModelScope.launch {
            notasRepository.retryFailedNota(id)
            refresh()
        }
    }

    private fun enqueueSyncIfPending() {
        viewModelScope.launch {
            val session = sessionStore.session.first() ?: return@launch
            val hayPendientes = notasRepository.observeNotas(session.username)
                .first()
                .any { it.syncStatus == SyncStatus.PENDING }
            if (hayPendientes) syncScheduler.enqueueSync()
        }
    }

    fun refresh() {
        if (isRefreshingFlow.value) return
        isRefreshingFlow.value = true
        syncStateFlow.value = SyncBannerState.Loading
        viewModelScope.launch {
            try {
                syncStateFlow.value = when (val result = notasRepository.refresh()) {
                    is RefreshResult.Success -> SyncBannerState.Synced(
                        syncedAtLabel = LocalTime.now().format(TIME_FORMATTER),
                    )
                    RefreshResult.Offline -> SyncBannerState.OfflineCached
                    RefreshResult.Unauthorized -> SyncBannerState.Error("Sesión expirada o revocada")
                    is RefreshResult.Error -> SyncBannerState.Error(result.message)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                syncStateFlow.value = SyncBannerState.Error("Error inesperado al sincronizar")
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    fun verifySession() {
        if (isSessionBusyFlow.value) return
        isSessionBusyFlow.value = true
        viewModelScope.launch {
            try {
                val message = when (val result = authRepository.verifySession()) {
                    is NetworkResult.Success -> "Sesión activa confirmada: ${result.data}"
                    NetworkResult.Unauthorized -> "Sesión expirada o revocada"
                    is NetworkResult.NetworkError -> "No se pudo conectar al servidor"
                    is NetworkResult.HttpError -> "Error del servidor (${result.code})"
                    is NetworkResult.UnexpectedError -> "Error inesperado al verificar sesión"
                }
                eventsChannel.send(message)
            } finally {
                isSessionBusyFlow.value = false
            }
        }
    }

    fun logout() {
        if (isSessionBusyFlow.value) return
        isSessionBusyFlow.value = true
        viewModelScope.launch {
            try {
                authRepository.logout()
            } finally {
                isSessionBusyFlow.value = false
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
