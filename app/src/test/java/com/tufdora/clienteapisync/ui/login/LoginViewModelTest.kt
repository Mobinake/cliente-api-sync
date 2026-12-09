package com.tufdora.clienteapisync.ui.login

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.tufdora.clienteapisync.MainDispatcherRule
import com.tufdora.clienteapisync.data.FakeAuthRepository
import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.FakeSyncScheduler
import com.tufdora.clienteapisync.data.network.NetworkResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class LoginViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createViewModel(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        sessionStore: FakeSessionStore = FakeSessionStore(initialBaseUrl = "http://192.168.1.50:8000/"),
        authRepository: FakeAuthRepository = FakeAuthRepository(),
        syncScheduler: FakeSyncScheduler = FakeSyncScheduler(),
    ): LoginViewModel = LoginViewModel(
        savedStateHandle = savedStateHandle,
        sessionStore = sessionStore,
        authRepository = authRepository,
        syncScheduler = syncScheduler,
    )

    @Test
    fun `validation enables submit only when url, user and password are valid`() = runTest {
        val vm = createViewModel()

        vm.uiState.test {
            val initial = awaitItem()
            assertEquals("http://192.168.1.50:8000/", initial.baseUrl)
            assertFalse(initial.isSubmitEnabled)

            vm.onBaseUrlChange("bad-url")
            val badUrl = awaitItem()
            assertNotNull(badUrl.baseUrlError)
            assertFalse(badUrl.isSubmitEnabled)

            vm.onBaseUrlChange("http://10.0.2.2:8000")
            val validUrl = awaitItem()
            assertNull(validUrl.baseUrlError)

            vm.onUsernameChange("demo")
            awaitItem()
            vm.onPasswordChange("demo1234")
            val ready = awaitItem()
            assertTrue(ready.isSubmitEnabled)
        }
    }

    @Test
    fun `successful login clears password`() = runTest {
        val authRepo = FakeAuthRepository()
        val vm = createViewModel(authRepository = authRepo)

        vm.uiState.test {
            awaitItem()
            vm.onUsernameChange("demo")
            awaitItem()
            vm.onPasswordChange("demo1234")
            awaitItem()

            vm.submit()
            val afterSuccess = expectMostRecentItem()
            assertEquals("", afterSuccess.password)
            assertNull(afterSuccess.errorMessage)
            assertEquals(Triple("http://192.168.1.50:8000/", "demo", "demo1234"), authRepo.lastLoginCall)
        }
    }

    @Test
    fun `unauthorized maps to friendly error message`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            nextLoginResult = NetworkResult.Unauthorized
        }
        val vm = createViewModel(authRepository = authRepo)

        vm.uiState.test {
            awaitItem()
            vm.onUsernameChange("demo")
            awaitItem()
            vm.onPasswordChange("wrong")
            awaitItem()

            vm.submit()
            val state = expectMostRecentItem()
            assertEquals("Usuario o contraseña incorrectos", state.errorMessage)
            assertFalse(state.isLoading)
        }
    }

    @Test
    fun `network error maps to connection error message`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            nextLoginResult = NetworkResult.NetworkError(IOException("unreachable"))
        }
        val vm = createViewModel(authRepository = authRepo)

        vm.uiState.test {
            awaitItem()
            vm.onUsernameChange("demo")
            awaitItem()
            vm.onPasswordChange("demo1234")
            awaitItem()

            vm.submit()
            val state = expectMostRecentItem()
            assertEquals("No se pudo conectar al servidor", state.errorMessage)
        }
    }

    @Test
    fun `savedStateHandle preserves baseUrl and username but not password`() = runTest {
        val savedState = SavedStateHandle()
        val vm1 = createViewModel(savedStateHandle = savedState)
        vm1.onBaseUrlChange("http://192.168.0.10:8000/")
        vm1.onUsernameChange("vet1")
        vm1.onPasswordChange("supersecret")

        val vm2 = createViewModel(savedStateHandle = savedState)
        vm2.uiState.test {
            val restored = awaitItem()
            assertEquals("http://192.168.0.10:8000/", restored.baseUrl)
            assertEquals("vet1", restored.username)
            assertEquals("", restored.password)
        }
    }
}
