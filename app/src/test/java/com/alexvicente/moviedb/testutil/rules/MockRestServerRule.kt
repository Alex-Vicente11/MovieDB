package com.alexvicente.moviedb.testutil.rules

import com.alexvicente.moviedb.core.data.network.NetworkModule
import com.alexvicente.moviedb.core.data.network.interceptor.AuthInterceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.rules.ExternalResource

/**
 * MockWebServer con el OkHttpClient y el Retrofit que crea NetworkModule. Solo cambia el host:
 * la ruta base ("/3/"), los interceptores y el Gson son los de producción.
 *
 * No se usa NetworkModule.provideAuthInterceptor(): lleva el token real de local.properties, y en
 * debug el logging lo imprimiría en los resultados de los tests, que el CI publica como artefacto.
 */
class MockRestServerRule : ExternalResource() {

    val server = MockWebServer()

    // lazy: server.url() necesita el servidor ya iniciado. El interceptor solo añade el token a ese host.
    val client: OkHttpClient by lazy {
        NetworkModule.provideOkHttpClient(
            authInterceptor = AuthInterceptor("token-de-prueba", tmdbHost = server.url("/").host),
            certificatePinner = NetworkModule.provideCertificatePinner()
        )
    }

    override fun before() {
        server.start()
    }

    override fun after() {
        server.shutdown()
    }

    /** [configure] solo sirve para acortar timeouts: nunca se esperan los 30 segundos reales. */
    fun <T> api(service: Class<T>, configure: OkHttpClient.Builder.() -> Unit = {}): T {
        val production = NetworkModule.provideRetrofit(client.newBuilder().apply(configure).build())
        return production.newBuilder()
            .baseUrl(server.url(production.baseUrl().encodedPath))
            .build()
            .create(service)
    }

    fun enqueueJson(body: String) {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json;charset=utf-8")
                .setBody(body)
        )
    }
}