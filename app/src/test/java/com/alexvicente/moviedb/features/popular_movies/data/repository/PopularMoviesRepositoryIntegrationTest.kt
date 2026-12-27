package com.alexvicente.moviedb.features.popular_movies.data.repository

import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.local.dao.MovieDao
import com.alexvicente.moviedb.core.data.local.entity.MovieEntity
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.testutil.extensions.awaitError
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.rules.MockGraphQlServerRule
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * El repositorio con el ApolloClient real: qué hace con cada respuesta que puede dar el proxy.
 * PopularMoviesRepositoryImplTest usa un ApolloCall simulado y responde lo que cada test supone;
 * aquí es Apollo quien convierte el HTTP y el JSON en data, errors o exception.
 *
 * Room sigue simulado: se prueba con la base real en la rama de persistencia.
 */
class PopularMoviesRepositoryIntegrationTest {

    @get:Rule
    val graphQl = MockGraphQlServerRule()

    private val movieDao: MovieDao = mockk(relaxed = true)
    private lateinit var repository: PopularMoviesRepositoryImpl

    @Before
    fun setUp() {
        repository = PopularMoviesRepositoryImpl(graphQl.apolloClient, movieDao)
        coEvery { movieDao.getPopularMovies() } returns flowOf(emptyList())
        coEvery { movieDao.getLastCacheTime() } returns null
    }

    private fun setupExpiredCache() {
        val twoHoursAgo = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
        val cachedMovie = MovieEntity(
            id = 1, title = "En caché", overview = "", posterPath = "/cache.jpg", backdropPath = null,
            voteAverage = 7.0, voteCount = 10, releaseDate = "2020-01-01", popularity = 5.0,
            isPopular = true, cachedAt = twoHoursAgo
        )
        coEvery { movieDao.getPopularMovies() } returns flowOf(listOf(cachedMovie))
        coEvery { movieDao.getLastCacheTime() } returns twoHoursAgo
    }

    // Los 3 segundos que Turbine espera por defecto son pocos para una conexión real en un CI lento.
    private suspend fun testPopularMovies(
        validate: suspend TurbineTestContext<Resource<List<Movie>>>.() -> Unit
    ) = repository.getPopularMovies().test(timeout = 15.seconds, validate = validate)

    private fun movieJson(id: Int, backdropPath: String) = """
        {"id": $id, "title": " El origen ", "overview": "Un ladrón de sueños",
         "posterPath": "/poster.jpg", "backdropPath": $backdropPath, "releaseDate": "2010-07-15",
         "voteAverage": 8.4, "voteCount": 36000, "popularity": 91.5,
         "genres": [{"id": 28, "name": "Acción"}]}
    """.trimIndent()

    private fun verifyNothingIsSaved() {
        coVerify(exactly = 0) { movieDao.replacePopularMovies(any()) }
    }

    @Test
    fun whenProxyReturnsMovies_emitsThemMappedAndSavesThem() = runTest {
        graphQl.enqueueJson(
            """{"data": {"popularMovies": [${movieJson(27205, backdropPath = "\"/backdrop.jpg\"")}]}}"""
        )

        testPopularMovies {
            awaitLoading()
            awaitSuccess { movies ->
                with(movies.single()) {
                    assertThat(id).isEqualTo(27205)
                    assertThat(title).isEqualTo("El origen")
                    assertThat(overview).isEqualTo("Un ladrón de sueños")
                    assertThat(posterPath).isEqualTo("/poster.jpg")
                    assertThat(backdropPath).isEqualTo("/backdrop.jpg")
                    assertThat(releaseDate).isEqualTo("2010-07-15")
                    assertThat(voteAverage).isEqualTo(8.4)
                    assertThat(voteCount).isEqualTo(36000)
                    assertThat(popularity).isEqualTo(91.5)
                }
            }
            awaitComplete()
        }

        coVerify(exactly = 1) {
            movieDao.replacePopularMovies(match { saved -> saved.single().id == 27205 })
        }
    }

    // -- Errores GraphQL: el HTTP es 200 y el fallo viene en el cuerpo -------------------------

    @Test
    fun whenProxyReturnsOnlyErrors_emitsTheServerMessageAndSavesNothing() = runTest {
        graphQl.enqueueJson("""{"data": null, "errors": [{"message": "TMDB no responde"}]}""")

        testPopularMovies {
            awaitLoading()
            awaitError { message -> assertThat(message).isEqualTo("TMDB no responde") }
            awaitComplete()
        }

        verifyNothingIsSaved()
    }

    // Caracterización: si hay datos, los errores se ignoran sin dejar rastro. Con este esquema solo puede
    // pasar por un campo que admita null: backdropPath, el único de la consulta.
    @Test
    fun whenProxyReturnsMoviesAndErrors_emitsTheMoviesAndIgnoresTheErrors() = runTest {
        graphQl.enqueueJson(
            """
            {"data": {"popularMovies": [${movieJson(27205, backdropPath = "null")}]},
             "errors": [{"message": "Sin imagen", "path": ["popularMovies", 0, "backdropPath"]}]}
            """.trimIndent()
        )

        testPopularMovies {
            awaitLoading()
            awaitSuccess { movies ->
                assertThat(movies.single().id).isEqualTo(27205)
                assertThat(movies.single().backdropPath).isNull()
            }
            awaitComplete()
        }
    }

    // Caracterización: una respuesta sin datos ni errores se toma como una lista vacía. Se borra una caché
    // que aún servía y la pantalla se queda sin películas. Hay un pendiente para tratarla como error.
    @Test
    fun whenProxyReturnsNeitherDataNorErrors_replacesTheCacheWithAnEmptyList() = runTest {
        setupExpiredCache()
        graphQl.enqueueJson("""{"data": null}""")

        testPopularMovies {
            awaitLoading()
            awaitSuccess { movies -> assertThat(movies.single().title).isEqualTo("En caché") }
            awaitSuccess { movies -> assertThat(movies).isEmpty() }
            awaitComplete()
        }

        coVerify(exactly = 1) { movieDao.replacePopularMovies(emptyList()) }
    }

    // Caracterización: una lista vacía de verdad también borra la caché. El proxy la devuelve si TMDB responde
    // sin resultados, algo que no es normal en la primera página de populares.
    @Test
    fun whenProxyReturnsAnEmptyList_replacesTheCacheWithAnEmptyList() = runTest {
        setupExpiredCache()
        graphQl.enqueueJson("""{"data": {"popularMovies": []}}""")

        testPopularMovies {
            awaitLoading()
            awaitSuccess { movies -> assertThat(movies.single().title).isEqualTo("En caché") }
            awaitSuccess { movies -> assertThat(movies).isEmpty() }
            awaitComplete()
        }

        coVerify(exactly = 1) { movieDao.replacePopularMovies(emptyList()) }
    }

    // -- Fallos de HTTP y de red: Apollo no los lanza, los entrega en response.exception ---------

    @Test
    fun whenProxyReturns500_emitsServerErrorAndSavesNothing() = runTest {
        graphQl.enqueueJson("""{"message": "Internal Server Error"}""", code = 500)

        testPopularMovies {
            awaitLoading()
            awaitError { message -> assertThat(message).isEqualTo(Constants.ERROR_SERVER) }
            awaitComplete()
        }

        verifyNothingIsSaved()
    }

    @Test
    fun whenProxyIsUnreachable_emitsConnectionErrorAndSavesNothing() = runTest {
        graphQl.server.shutdown()

        testPopularMovies {
            awaitLoading()
            awaitError { message -> assertThat(message).isEqualTo(Constants.ERROR_NETWORK) }
            awaitComplete()
        }

        verifyNothingIsSaved()
    }
}
