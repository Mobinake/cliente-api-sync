package com.tufdora.clienteapisync.data

import com.tufdora.clienteapisync.data.auth.AuthRepository
import com.tufdora.clienteapisync.data.network.NetworkResult
import com.tufdora.clienteapisync.data.session.Session
import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeSessionStore(
    initialSession: Session? = null,
    initialBaseUrl: String = "http://10.0.2.2:8000/",
) : SessionStore {

    private val _session = MutableStateFlow(initialSession)
    private val _baseUrl = MutableStateFlow(initialBaseUrl)

    var clearSessionCount: Int = 0
        private set

    override val session: Flow<Session?> = _session.asStateFlow()
    override val baseUrl: Flow<String> = _baseUrl.asStateFlow()

    override suspend fun saveSession(session: Session) {
        _session.value = session
    }

    override suspend fun clearSession() {
        clearSessionCount += 1
        _session.value = null
    }

    override suspend fun setBaseUrl(baseUrl: String) {
        _baseUrl.value = baseUrl
    }

    override suspend fun currentToken(): String? = _session.value?.token

    override suspend fun currentBaseUrl(): String = _baseUrl.value
}

class FakeAuthRepository : AuthRepository {

    var nextLoginResult: NetworkResult<Unit> = NetworkResult.Success(Unit)
    var nextVerifyResult: NetworkResult<String> = NetworkResult.Success("demo")

    var lastLoginCall: Triple<String, String, String>? = null
        private set
    var logoutCalledCount: Int = 0
        private set

    override suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): NetworkResult<Unit> {
        lastLoginCall = Triple(baseUrl, username, password)
        return nextLoginResult
    }

    override suspend fun verifySession(): NetworkResult<String> = nextVerifyResult

    override suspend fun logout() {
        logoutCalledCount += 1
    }
}
