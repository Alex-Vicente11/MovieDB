package com.alexvicente.moviedb.core.data.network.interceptor

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * AuthInterceptor dentro de una cadena OkHttp real: lo que se verifica es la petición
 * que ve el servidor, no una llamada aislada a intercept().
 *
 * Los nombres de cabecera van como literales a propósito: son el contrato HTTP, y si se
 * leyeran de NetworkConfig un cambio accidental de la constante no haría fallar el test.
 */
class AuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setResponseCode(200))
        client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor("token-de-prueba"))
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun send(path: String = "/ping") {
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().close()
    }

    @Test
    fun whenRequestIsSent_authorizationHeaderCarriesTheBearerToken() {
        send()

        assertThat(server.takeRequest().getHeader("Authorization"))
            .isEqualTo("Bearer token-de-prueba")
    }

    @Test
    fun whenRequestIsSent_acceptHeaderRequestsJson() {
        send()

        assertThat(server.takeRequest().getHeader("Accept")).isEqualTo("application/json")
    }

    @Test
    fun whenRequestIsSent_pathAndQueryAreNotModified() {
        send("/search/movie?query=batman")

        assertThat(server.takeRequest().path).isEqualTo("/search/movie?query=batman")
    }
}
