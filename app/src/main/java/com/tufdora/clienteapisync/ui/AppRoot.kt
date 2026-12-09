package com.tufdora.clienteapisync.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tufdora.clienteapisync.ui.login.LoginRoute
import com.tufdora.clienteapisync.ui.notaform.NotaFormRoute as NotaFormRouteScreen
import com.tufdora.clienteapisync.ui.notas.NotasListRoute
import kotlinx.serialization.Serializable

@Serializable
data object NotasListRoute

@Serializable
data class NotaFormRoute(val notaId: String = "")

/**
 * Gate de autenticación raíz fuera del [NavHost] para evitar fugas en el back stack.
 */
@Composable
fun AppRoot(
    viewModel: AppViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()

    when (val state = authState) {
        AuthState.Checking -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        AuthState.LoggedOut -> LoginRoute()
        is AuthState.LoggedIn -> MainNavHost(username = state.username)
    }
}

@Composable
private fun MainNavHost(username: String) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = NotasListRoute,
    ) {
        composable<NotasListRoute> {
            NotasListRoute(
                username = username,
                onCreateNota = { navController.navigate(NotaFormRoute()) },
                onEditNota = { id -> navController.navigate(NotaFormRoute(notaId = id)) },
            )
        }
        composable<NotaFormRoute> {
            NotaFormRouteScreen(
                onDone = { navController.popBackStack() },
            )
        }
    }
}
