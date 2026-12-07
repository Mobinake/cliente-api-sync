package com.tufdora.clienteapisync.data.network

import com.tufdora.clienteapisync.data.FakeSessionStore
import com.tufdora.clienteapisync.data.session.Session
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class NetworkInterceptorsTest {

    private lateinit var server: MockWebServer
    private lateinit var sessionStore: FakeSessionStore
    private lateinit var api: NotasApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        sessionStore = FakeSessionStore(
            initialSession = Session(token = "secret-token", username = "demo"),
            initialBaseUrl = server.url("/").toString(),
        )

        val client = OkHttpClient.Builder()
            .addInterceptor(BaseUrlInterceptor(sessionStore))
            .addInterceptor(AuthInterceptor(sessionStore))
            .addInterceptor(UnauthorizedInterceptor(sessionStore))
            .build()

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        api = Retrofit.Builder()
            .baseUrl("http://localhost/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(NotasApi::class.java)
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `rewrites base url and attaches bearer token`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"username":"demo"}""")
                .build(),
        )

        val me = api.me()
        assertEquals("demo", me.username)

        val recorded = server.takeRequest()
        assertEquals("/auth/me", recorded.target)
        assertEquals("Bearer secret-token", recorded.headers["Authorization"])
    }

    @Test
    fun `strips No-Authentication header and omits Authorization`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """{"access_token":"new-tok","token_type":"bearer","expires_in":3600,"username":"demo"}""",
                )
                .build(),
        )

        api.login(LoginRequest(username = "demo", password = "demo1234"))

        val recorded = server.takeRequest()
        assertEquals("/auth/login", recorded.target)
        assertNull(recorded.headers[AuthInterceptor.HEADER_NO_AUTH])
        assertNull(recorded.headers[AuthInterceptor.HEADER_AUTHORIZATION])
    }

    @Test
    fun `401 on authenticated request clears session`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .body("""{"detail":"Token inválido"}""")
                .build(),
        )

        val result = safeApiCall { api.me() }

        assertEquals(NetworkResult.Unauthorized, result)
        assertEquals(1, sessionStore.clearSessionCount)
        assertNull(sessionStore.currentToken())
    }

    @Test
    fun `401 on login does not clear existing session`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .body("""{"detail":"Credenciales inválidas"}""")
                .build(),
        )

        val result = safeApiCall {
            api.login(LoginRequest(username = "demo", password = "wrong"))
        }

        assertEquals(NetworkResult.Unauthorized, result)
        assertEquals(0, sessionStore.clearSessionCount)
        assertEquals("secret-token", sessionStore.currentToken())
    }
}
