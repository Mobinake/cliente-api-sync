package com.tufdora.clienteapisync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tufdora.clienteapisync.data.session.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Estado global de autenticación observado por el gate raíz de la aplicación.
 */
sealed interface AuthState {
    data object Checking : AuthState
    data class LoggedIn(val username: String) : AuthState
    data object LoggedOut : AuthState
}

@HiltViewModel
class AppViewModel @Inject constructor(
    sessionStore: SessionStore,
) : ViewModel() {

    val authState: StateFlow<AuthState> = sessionStore.session
        .map { session ->
            if (session != null) {
                AuthState.LoggedIn(session.username)
            } else {
                AuthState.LoggedOut
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AuthState.Checking,
        )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
