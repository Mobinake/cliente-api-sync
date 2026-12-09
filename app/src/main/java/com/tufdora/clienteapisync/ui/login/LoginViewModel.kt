package com.tufdora.clienteapisync.ui.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tufdora.clienteapisync.BuildConfig
import com.tufdora.clienteapisync.data.auth.AuthRepository
import com.tufdora.clienteapisync.data.network.BaseUrlNormalizer
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.session.SessionStore
import com.tufdora.clienteapisync.data.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val username: String = "",
    val password: String = "",
    val baseUrlError: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val isSubmitEnabled: Boolean
        get() = !isLoading &&
            BaseUrlNormalizer.normalize(baseUrl) != null &&
            username.isNotBlank() &&
            password.isNotBlank()
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val sessionStore: SessionStore,
    private val authRepository: AuthRepository,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val hadSavedBaseUrl = savedStateHandle.contains(KEY_BASE_URL)
    private var userEditedBaseUrl = false

    private val baseUrlFlow = savedStateHandle.getStateFlow(
        KEY_BASE_URL,
        BuildConfig.DEFAULT_BASE_URL,
    )
    private val usernameFlow = savedStateHandle.getStateFlow(KEY_USERNAME, "")

    // La contraseña nunca se guarda en SavedStateHandle para evitar persistirla en disco/bundle.
    private val passwordFlow = MutableStateFlow("")
    private val loadingFlow = MutableStateFlow(false)
    private val errorFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LoginUiState> = combine(
        baseUrlFlow,
        usernameFlow,
        passwordFlow,
        loadingFlow,
        errorFlow,
    ) { baseUrl, username, password, isLoading, errorMessage ->
        val baseUrlError = if (baseUrl.isNotBlank() && BaseUrlNormalizer.normalize(baseUrl) == null) {
            "Ingresá una URL http:// o https:// válida"
        } else {
            null
        }
        LoginUiState(
            baseUrl = baseUrl,
            username = username,
            password = password,
            baseUrlError = baseUrlError,
            isLoading = isLoading,
            errorMessage = errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LoginUiState(
            baseUrl = baseUrlFlow.value,
            username = usernameFlow.value,
        ),
    )

    init {
        if (!hadSavedBaseUrl) {
            viewModelScope.launch {
                val stored = sessionStore.currentBaseUrl()
                if (!userEditedBaseUrl) {
                    savedStateHandle[KEY_BASE_URL] = stored
                }
            }
        }
    }

    fun onBaseUrlChange(value: String) {
        userEditedBaseUrl = true
        savedStateHandle[KEY_BASE_URL] = value
        errorFlow.value = null
    }

    fun onUsernameChange(value: String) {
        savedStateHandle[KEY_USERNAME] = value
        errorFlow.value = null
    }

    fun onPasswordChange(value: String) {
        passwordFlow.value = value
        errorFlow.value = null
    }

    fun submit() {
        val snapshot = uiState.value
        if (!snapshot.isSubmitEnabled) return

        loadingFlow.value = true
        errorFlow.value = null
        viewModelScope.launch {
            val result = authRepository.login(
                baseUrl = snapshot.baseUrl,
                username = snapshot.username,
                password = snapshot.password,
            )
            loadingFlow.value = false
            when (result) {
                is NetworkResult.Success -> {
                    passwordFlow.value = ""
                    syncScheduler.enqueueSync()
                }
                NetworkResult.Unauthorized -> errorFlow.value = "Usuario o contraseña incorrectos"
                is NetworkResult.NetworkError -> errorFlow.value = "No se pudo conectar al servidor"
                is NetworkResult.HttpError -> errorFlow.value = "Error del servidor (${result.code})"
                is NetworkResult.UnexpectedError -> errorFlow.value = "Error inesperado al iniciar sesión"
            }
        }
    }

    private companion object {
        const val KEY_BASE_URL = "login_base_url"
        const val KEY_USERNAME = "login_username"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
