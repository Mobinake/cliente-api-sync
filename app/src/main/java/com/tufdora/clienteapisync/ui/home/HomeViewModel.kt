package com.tufdora.clienteapisync.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tufdora.clienteapisync.BuildConfig
import com.tufdora.clienteapisync.data.auth.AuthRepository
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.session.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    sessionStore: SessionStore,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val busyFlow = MutableStateFlow(false)
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        sessionStore.baseUrl,
        busyFlow,
        statusMessageFlow,
    ) { baseUrl, isBusy, statusMessage ->
        HomeUiState(
            baseUrl = baseUrl,
            isBusy = isBusy,
            statusMessage = statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = HomeUiState(),
    )

    fun verifySession() {
        if (busyFlow.value) return
        busyFlow.value = true
        statusMessageFlow.value = null
        viewModelScope.launch {
            val result = authRepository.verifySession()
            busyFlow.value = false
            statusMessageFlow.value = when (result) {
                is NetworkResult.Success -> "Sesión activa confirmada: ${result.data}"
                NetworkResult.Unauthorized -> "Sesión expirada o revocada"
                is NetworkResult.NetworkError -> "No se pudo conectar al servidor"
                is NetworkResult.HttpError -> "Error del servidor (${result.code})"
                is NetworkResult.UnexpectedError -> "Error inesperado al verificar sesión"
            }
        }
    }

    fun logout() {
        if (busyFlow.value) return
        busyFlow.value = true
        viewModelScope.launch {
            try {
                authRepository.logout()
            } finally {
                busyFlow.value = false
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
