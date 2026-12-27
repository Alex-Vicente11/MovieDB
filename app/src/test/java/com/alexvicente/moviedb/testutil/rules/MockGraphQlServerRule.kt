package com.alexvicente.moviedb.testutil.rules

import com.alexvicente.moviedb.core.data.network.NetworkModule
import com.alexvicente.moviedb.core.data.network.interceptor.AuthInterceptor
import com.apollographql.apollo.ApolloClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.rules.ExternalResource

/**
 * MockWebServer con el ApolloClient que crea NetworkModule, sobre el OkHttpClient de producción.
 * Solo cambia la URL. Como en [MockRestServerRule], el token es falso para no imprimir el real.
 */
class MockGraphQlServerRule : ExternalResource() {

    val server = MockWebServer()

    lateinit var apolloClient: ApolloClient
        private set

    override fun before() {
        server.start()
        val okHttpClient = NetworkModule.provideOkHttpClient(
            authInterceptor = AuthInterceptor("token-de-prueba"),
            certificatePinner = NetworkModule.provideCertificatePinner()
        )
        apolloClient = NetworkModule.provideApolloClient(okHttpClient).newBuilder()
            .serverUrl(server.url("/graphql").toString())
            .build()
    }

    override fun after() {
        apolloClient.close()
        server.shutdown()
    }

    /** GraphQL responde 200 también cuando hay errores: van en el cuerpo, junto a "data". */
    fun enqueueJson(body: String, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Type", "application/json;charset=utf-8")
                .setBody(body)
        )
    }
}
