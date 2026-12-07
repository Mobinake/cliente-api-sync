package com.tufdora.clienteapisync.data.network

import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Limpia la sesión local cuando una petición autenticada recibe `401 Unauthorized`.
 */
class UnauthorizedInterceptor(
    private val sessionStore: SessionStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val wasAuthenticated = request.header(AuthInterceptor.HEADER_AUTHORIZATION) != null
        if (response.code == 401 && wasAuthenticated) {
            // runBlocking corre en hilo worker de OkHttp; invalida la sesión de forma síncrona.
            runBlocking { sessionStore.clearSession() }
        }
        return response
    }
}
