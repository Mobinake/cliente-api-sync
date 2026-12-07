package com.tufdora.clienteapisync.data.network

import com.tufdora.clienteapisync.data.session.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Reescribe esquema, host y puerto de cada request según la URL configurada en [SessionStore].
 */
class BaseUrlInterceptor(
    private val sessionStore: SessionStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // runBlocking corre únicamente en el hilo dispatcher de OkHttp, nunca en Main.
        val rawBaseUrl = runBlocking { sessionStore.currentBaseUrl() }
        val target = BaseUrlNormalizer.normalize(rawBaseUrl)?.toHttpUrlOrNull()
            ?: throw IOException("URL base inválida: $rawBaseUrl")

        val updatedUrl = request.url.newBuilder()
            .scheme(target.scheme)
            .host(target.host)
            .port(target.port)
            .build()

        return chain.proceed(
            request.newBuilder()
                .url(updatedUrl)
                .build(),
        )
    }
}
