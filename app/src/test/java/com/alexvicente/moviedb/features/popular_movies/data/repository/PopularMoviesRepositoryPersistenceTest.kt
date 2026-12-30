package com.alexvicente.moviedb.features.popular_movies.data.repository

import android.app.Application
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.local.dao.MovieDao
import com.alexvicente.moviedb.core.data.local.mapper.toEntity
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.alexvicente.moviedb.testutil.rules.InMemoryDatabaseRule
import com.alexvicente.moviedb.testutil.rules.MockGraphQlServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

/**
 * El repositorio con Apollo y Room reales. Solo prueba lo que un DAO simulado no puede demostrar:
 * que lo guardado en una visita es lo que lee la siguiente, y qué queda en la tabla.
 *
 * Los errores del proxy están en PopularMoviesRepositoryIntegrationTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PopularMoviesRepositoryPersistenceTest {

    @get:Rule
    val graphQl = MockGraphQlServerRule()

    @get:Rule
    val database = InMemoryDatabaseRule()

    private lateinit var movieDao: MovieDao
    private lateinit var repository: PopularMoviesRepositoryImpl

    private val oldMovie = MovieFactory.createMovie(id = 1, title = "Vieja")
    private val newMovie = MovieFactory.createMovie(id = 2, title = "Nueva")

    @Before
    fun setUp() {
        movieDao = database.db.movieDao()
        repository = PopularMoviesRepositoryImpl(graphQl.apolloClient, movieDao)
    }

    // Los 3 segundos que Turbine espera por defecto son pocos para una conexión real en un CI lento.
    private suspend fun testPopularMovies(
        validate: suspend TurbineTestContext<Resource<List<Movie>>>.() -> Unit
    ) = repository.getPopularMovies().test(timeout = 15.seconds, validate = validate)

    private fun enqueueMovies(vararg movies: Movie) {
        graphQl.enqueueJson("""{"data": {"popularMovies": [${movies.joinToString { it.toJson() }}]}}""")
    }

    private fun Movie.toJson() = """
        {"id": $id, "title": "$title", "overview": "$overview",
         "posterPath": ${posterPath.toJson()}, "backdropPath": ${backdropPath.toJson()},
         "releaseDate": "$releaseDate", "voteAverage": $voteAverage, "voteCount": $voteCount,
         "popularity": $popularity}
    """.trimIndent()

    private fun String?.toJson() = if (this == null) "null" else "\"$this\""

    private suspend fun saveExpiredCache(movie: Movie) {
        val twoHoursAgo = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
        movieDao.insertMovies(listOf(movie.toEntity(isPopular = true).copy(cachedAt = twoHoursAgo)))
    }

    private suspend fun savedMovieIds() = movieDao.getPopularMovies().first().map { it.id }

    @Test
    fun whenMoviesComeFromTheNetwork_theNextVisitReadsTheSameOnesFromRoom() = runTest {
        // Given - de mayor a menor popularidad, el orden en que las lee el DAO. La segunda, sin imágenes
        val movies = listOf(
            MovieFactory.createMovie(
                id = 27205, title = "El origen", overview = "Un ladrón de sueños",
                posterPath = "/poster.jpg", backdropPath = "/backdrop.jpg",
                voteAverage = 8.4, voteCount = 36000, releaseDate = "2010-07-15", popularity = 91.5
            ),
            MovieFactory.createMovie(id = 550, posterPath = null, backdropPath = null, popularity = 70.5)
        )
        enqueueMovies(*movies.toTypedArray())
        // Otra respuesta en cola: si la segunda visita pidiera la red, llegaría esta película
        enqueueMovies(newMovie)

        // When / Then - primera visita: red
        testPopularMovies {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(movies) }
            awaitComplete()
        }

        // When / Then - segunda visita, dentro de los 30 minutos: solo Room
        testPopularMovies {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(movies) }
            awaitComplete()
        }
        assertThat(graphQl.server.requestCount).isEqualTo(1)
    }

    @Test
    fun whenTheCacheIsExpired_emitsItThenTheNetworkAndOnlyTheNewMoviesRemain() = runTest {
        // Given
        saveExpiredCache(oldMovie)
        enqueueMovies(newMovie)

        // When / Then
        testPopularMovies {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(oldMovie) }
            awaitSuccess { assertThat(it).containsExactly(newMovie) }
            awaitComplete()
        }
        assertThat(savedMovieIds()).containsExactly(newMovie.id)
    }

    @Test
    fun whenTheNetworkReturnsNoMovies_theSavedOnesAreNotDeleted() = runTest {
        // Given
        saveExpiredCache(oldMovie)
        enqueueMovies()

        // When / Then
        testPopularMovies {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(oldMovie) }
            awaitComplete()
        }
        // Sin la petición, el test pasaría sin haber recibido la respuesta vacía
        assertThat(graphQl.server.requestCount).isEqualTo(1)
        assertThat(savedMovieIds()).containsExactly(oldMovie.id)
    }
}