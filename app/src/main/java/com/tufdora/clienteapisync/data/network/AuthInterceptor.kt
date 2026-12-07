package com.tufdora.clienteapisync.data.network

import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adjunta el encabezado `Authorization: Bearer` salvo que el endpoint marque `No-Authentication`.
 */
class AuthInterceptor(
    private val sessionStore: SessionStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val skipAuth = original.header(HEADER_NO_AUTH) != null
        val builder = original.newBuilder().removeHeader(HEADER_NO_AUTH)

        if (!skipAuth) {
            // runBlocking corre en hilo worker de OkHttp para leer el token cifrado de DataStore.
            val token = runBlocking { sessionStore.currentToken() }
            if (!token.isNullOrBlank()) {
                builder.header(HEADER_AUTHORIZATION, "Bearer $token")
            }
        }

        return chain.proceed(builder.build())
    }

    companion object {
        const val HEADER_NO_AUTH = "No-Authentication"
        const val HEADER_AUTHORIZATION = "Authorization"
    }
}
