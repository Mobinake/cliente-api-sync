package com.tufdora.clienteapisync.data.network

import retrofit2.HttpException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Resultado tipado para llamadas de red sin exponer excepciones crudas a la capa UI.
 */
sealed interface NetworkResult<out T> {
    data class Success<T>(val data: T) : NetworkResult<T>
    data object Unauthorized : NetworkResult<Nothing>
    data class HttpError(val code: Int, val message: String?) : NetworkResult<Nothing>
    data class NetworkError(val cause: IOException) : NetworkResult<Nothing>
    data class UnexpectedError(val cause: Throwable) : NetworkResult<Nothing>
}

/**
 * Ejecuta una llamada Retrofit traduciendo fallos de red/HTTP a [NetworkResult] y preservando cancelaciones.
 */
suspend inline fun <T> safeApiCall(block: suspend () -> T): NetworkResult<T> {
    return try {
        NetworkResult.Success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (http: HttpException) {
        if (http.code() == 401) {
            NetworkResult.Unauthorized
        } else {
            NetworkResult.HttpError(code = http.code(), message = http.message())
        }
    } catch (io: IOException) {
        NetworkResult.NetworkError(io)
    } catch (throwable: Throwable) {
        NetworkResult.UnexpectedError(throwable)
    }
}
