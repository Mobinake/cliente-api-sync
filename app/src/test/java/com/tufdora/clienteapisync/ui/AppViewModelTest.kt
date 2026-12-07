package com.tufdora.clienteapisync.ui

import app.cash.turbine.test
import com.tufdora.clienteapisync.MainDispatcherRule
import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.session.Session
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AppViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `reflects session transitions between LoggedOut and LoggedIn`() = runTest {
        val store = FakeSessionStore(initialSession = null)
        val viewModel = AppViewModel(store)

        viewModel.authState.test {
            assertEquals(AuthState.LoggedOut, awaitItem())

            store.saveSession(Session(token = "abc", username = "demo"))
            assertEquals(AuthState.LoggedIn("demo"), awaitItem())

            store.clearSession()
            assertEquals(AuthState.LoggedOut, awaitItem())
        }
    }
}
