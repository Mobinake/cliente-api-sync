package com.tufdora.clienteapisync.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class SafeApiCallTest {

    @Test
    fun `maps IOException to NetworkError`() = runTest {
        val result = safeApiCall<String> {
            throw IOException("timeout")
        }
        assertTrue(result is NetworkResult.NetworkError)
    }

    @Test
    fun `maps HttpException 401 to Unauthorized`() = runTest {
        val errorResponse = Response.error<String>(
            401,
            """{"detail":"Unauthorized"}""".toResponseBody("application/json".toMediaType()),
        )
        val result = safeApiCall<String> {
            throw HttpException(errorResponse)
        }
        assertEquals(NetworkResult.Unauthorized, result)
    }

    @Test
    fun `maps HttpException 500 to HttpError`() = runTest {
        val errorResponse = Response.error<String>(
            500,
            """{"detail":"Server Error"}""".toResponseBody("application/json".toMediaType()),
        )
        val result = safeApiCall<String> {
            throw HttpException(errorResponse)
        }
        assertTrue(result is NetworkResult.HttpError)
        assertEquals(500, (result as NetworkResult.HttpError).code)
    }

    @Test(expected = CancellationException::class)
    fun `rethrows CancellationException`() = runTest {
        safeApiCall<String> {
            throw CancellationException("cancelled")
        }
    }
}
