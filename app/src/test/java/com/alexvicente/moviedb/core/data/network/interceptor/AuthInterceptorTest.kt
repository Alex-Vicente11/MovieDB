package com.alexvicente.moviedb.core.data.network.interceptor

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * AuthInterceptor dentro de una cadena OkHttp real: lo que se verifica es la petición
 * que ve el servidor, no una llamada aislada a intercept().
 *
 * Los nombres de cabecera van como literales a propósito: son el contrato HTTP, y si se
 * leyeran de NetworkConfig un cambio accidental de la constante no haría fallar el test.
 */
class AuthInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setResponseCode(200))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // MockWebServer hace de TMDB, salvo que el test indique otro host.
    private fun send(path: String = "/ping", tmdbHost: String = server.url("/").host) {
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor("token-de-prueba", tmdbHost))
            .build()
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

    @Test
    fun whenRequestGoesToAnotherHost_itCarriesNeitherTheTokenNorTheAcceptHeader() {
        send(tmdbHost = "otro-host.test")

        val request = server.takeRequest()
        assertThat(request.getHeader("Authorization")).isNull()
        assertThat(request.getHeader("Accept")).isNull()
    }

    // Los demás tests indican el host; este usa el de producción. Un segundo interceptor anota la cabecera
    // y corta la petición: el test nunca sale a la red.
    @Test
    fun whenNoHostIsGiven_theTokenGoesToTmdb() {
        var authorization: String? = null
        val offlineClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor("token-de-prueba"))
            .addInterceptor { chain ->
                authorization = chain.request().header("Authorization")
                throw IOException("sin red en los tests")
            }
            .build()

        val request = Request.Builder().url("https://api.themoviedb.org/3/ping").build()
        runCatching { offlineClient.newCall(request).execute() }

        assertThat(authorization).isEqualTo("Bearer token-de-prueba")
    }
}