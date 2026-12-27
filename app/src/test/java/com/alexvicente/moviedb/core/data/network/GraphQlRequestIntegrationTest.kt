package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.graphql.PopularMoviesQuery
import com.alexvicente.moviedb.testutil.rules.MockGraphQlServerRule
import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonParser
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Lo que el ApolloClient de NetworkModule envía al proxy de GraphQL, visto desde el servidor. */
class GraphQlRequestIntegrationTest {

    @get:Rule
    val graphQl = MockGraphQlServerRule()

    private suspend fun queryPage(page: Int) {
        graphQl.enqueueJson("""{"data": {"popularMovies": []}}""")
        graphQl.apolloClient.query(PopularMoviesQuery(page = page)).execute()
    }

    // Caracterización: el token sale hacia el proxy sin que haga falta. El proxy pide las películas a TMDB
    // con su propio token y no lee esta cabecera.
    @Test
    fun whenQueryIsSent_requestCarriesTheToken() = runTest {
        queryPage(1)

        assertThat(graphQl.server.takeRequest().getHeader("Authorization"))
            .isEqualTo("Bearer token-de-prueba")
    }

    // Caracterización: Apollo ya envía su Accept, y AuthInterceptor añade otro.
    @Test
    fun whenQueryIsSent_requestCarriesTwoAcceptHeaders() = runTest {
        queryPage(1)

        val accept = graphQl.server.takeRequest().headers.values("Accept")
        assertThat(accept).hasSize(2)
        assertThat(accept.last()).isEqualTo("application/json")
    }

    // Página 3 y no 1: el esquema del proxy usa 1 por defecto, y ocultaría una variable perdida.
    @Test
    fun whenQueryIsSent_postsOperationNameAndPage() = runTest {
        queryPage(3)

        val request = graphQl.server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertThat(body.get("operationName").asString).isEqualTo("PopularMovies")
        assertThat(body.getAsJsonObject("variables").get("page").asInt).isEqualTo(3)
    }

    // La regla reemplaza la URL, así que aquí se usa el cliente sin modificar. El interceptor anota a
    // dónde iba la petición y la corta: el test nunca sale a la red.
    @Test
    fun whenApolloClientIsProvided_queriesGoToTheProxy() = runTest {
        var requestedUrl: String? = null
        val offlineClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestedUrl = chain.request().url.toString()
                throw IOException("sin red en los tests")
            }
            .build()

        NetworkModule.provideApolloClient(offlineClient).query(PopularMoviesQuery(page = 1)).execute()

        assertThat(requestedUrl).isEqualTo("https://moviedb-graphql-proxy.onrender.com/graphql")
    }
}