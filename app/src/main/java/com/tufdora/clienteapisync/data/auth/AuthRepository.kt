package com.tufdora.clienteapisync.data.auth

import com.tufdora.clienteapisync.data.network.BaseUrlNormalizer
import com.tufdora.clienteapisync.data.network.LoginRequest
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.network.NotasApi
import com.tufdora.clienteapisync.data.network.safeApiCall
import com.tufdora.clienteapisync.data.session.Session
import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repositorio de autenticación que coordina API remota y almacenamiento cifrado de sesión.
 */
interface AuthRepository {
    suspend fun login(baseUrl: String, username: String, password: String): NetworkResult<Unit>

    suspend fun verifySession(): NetworkResult<String>

    suspend fun logout()
}

@Singleton
class DefaultAuthRepository @Inject constructor(
    private val notasApi: NotasApi,
    private val sessionStore: SessionStore,
) : AuthRepository {

    override suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): NetworkResult<Unit> {
        val normalizedUrl = BaseUrlNormalizer.normalize(baseUrl)
            ?: return NetworkResult.UnexpectedError(IllegalArgumentException("URL base inválida"))

        sessionStore.setBaseUrl(normalizedUrl)
        return when (val result = safeApiCall { notasApi.login(LoginRequest(username.trim(), password)) }) {
            is NetworkResult.Success -> {
                sessionStore.saveSession(
                    Session(
                        token = result.data.accessToken,
                        username = result.data.username,
                    ),
                )
                NetworkResult.Success(Unit)
            }
            is NetworkResult.Unauthorized -> result
            is NetworkResult.HttpError -> result
            is NetworkResult.NetworkError -> result
            is NetworkResult.UnexpectedError -> result
        }
    }

    override suspend fun verifySession(): NetworkResult<String> {
        return when (val result = safeApiCall { notasApi.me() }) {
            is NetworkResult.Success -> NetworkResult.Success(result.data.username)
            is NetworkResult.Unauthorized -> result
            is NetworkResult.HttpError -> result
            is NetworkResult.NetworkError -> result
            is NetworkResult.UnexpectedError -> result
        }
    }

    override suspend fun logout() {
        try {
            safeApiCall { notasApi.logout() }
        } finally {
            withContext(NonCancellable) {
                sessionStore.clearSession()
            }
        }
    }
}
