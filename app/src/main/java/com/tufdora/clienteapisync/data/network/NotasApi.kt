package com.tufdora.clienteapisync.data.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Definición Retrofit de la API FastAPI de notas y autenticación.
 */
interface NotasApi {

    @Headers("${AuthInterceptor.HEADER_NO_AUTH}: true")
    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @GET("auth/me")
    suspend fun me(): MeResponse

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    @GET("notas")
    suspend fun getNotas(): List<NotaDto>

    @POST("notas")
    suspend fun createNota(@Body request: NotaCreateDto): NotaDto

    @PATCH("notas/{id}")
    suspend fun updateNota(
        @Path("id") id: String,
        @Body request: NotaUpdateDto,
    ): NotaDto
}
