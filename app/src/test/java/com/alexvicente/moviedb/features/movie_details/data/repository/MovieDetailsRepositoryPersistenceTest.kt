package com.alexvicente.moviedb.features.movie_details.data.repository

import android.app.Application
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.local.dao.MovieDetailsDao
import com.alexvicente.moviedb.core.data.local.mapper.toDomain
import com.alexvicente.moviedb.core.data.local.mapper.toEntity
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.features.movie_details.data.remote.api.MovieDetailsApi
import com.alexvicente.moviedb.features.movie_details.domain.model.MovieDetails
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.MovieDetailsFactory
import com.alexvicente.moviedb.testutil.rules.InMemoryDatabaseRule
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

/**
 * El repositorio con Retrofit y Room reales. Solo prueba lo que un DAO simulado no puede demostrar:
 * que lo guardado en una visita, géneros incluidos, es lo que lee la siguiente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MovieDetailsRepositoryPersistenceTest {

    @get:Rule
    val rest = MockRestServerRule()

    @get:Rule
    val database = InMemoryDatabaseRule()

    private lateinit var dao: MovieDetailsDao
    private lateinit var repository: MovieDetailsRepositoryImpl

    // La fábrica deja las imágenes en null: aquí llevan valores distintos para detectar si se intercambian
    private val details = MovieDetailsFactory.createMovieDetails(
        id = 27205,
        posterPath = "/poster.jpg",
        backdropPath = "/backdrop.jpg"
    )

    @Before
    fun setUp() {
        dao = database.db.movieDetailsDao()
        repository = MovieDetailsRepositoryImpl(rest.api(MovieDetailsApi::class.java), dao)
    }

    // Los 3 segundos que Turbine espera por defecto son pocos para una conexión real en un CI lento.
    private suspend fun testDetails(
        validate: suspend TurbineTestContext<Resource<MovieDetails>>.() -> Unit
    ) = repository.getMovieDetails(details.id).test(timeout = 15.seconds, validate = validate)

    private fun MovieDetails.toJson() = """
        {"id": $id, "title": "$title", "overview": "$overview",
         "poster_path": "$posterPath", "backdrop_path": "$backdropPath",
         "vote_average": $voteAverage, "vote_count": $voteCount, "release_date": "$releaseDate",
         "popularity": $popularity, "runtime": $runtime, "budget": $budget, "revenue": $revenue,
         "genres": [${genres.joinToString { """{"id": ${it.id}, "name": "${it.name}"}""" }}],
         "tagline": "$tagline"}
    """.trimIndent()

    @Test
    fun whenDetailsComeFromTheNetwork_theNextVisitReadsTheSameOnesFromRoom() = runTest {
        // Given - otra respuesta en cola: si la segunda visita pidiera la red, llegaría ese título
        rest.enqueueJson(details.toJson())
        rest.enqueueJson(details.copy(title = "Segunda petición").toJson())

        // When / Then - primera visita: red
        testDetails {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(details) }
            awaitComplete()
        }

        // When / Then - segunda visita, dentro de los 30 minutos: solo Room
        testDetails {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(details) }
            awaitComplete()
        }
        assertThat(rest.server.requestCount).isEqualTo(1)
    }

    @Test
    fun whenTheCacheIsExpiredAndTheNetworkFails_emitsTheSavedDetails() = runTest {
        // Given
        val twoHoursAgo = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
        dao.insertMovieDetails(details.toEntity().copy(cachedAt = twoHoursAgo))
        rest.server.enqueue(MockResponse().setResponseCode(500))

        // When / Then
        testDetails {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(details) }
            awaitComplete()
        }
        // Sin la petición, el test pasaría aunque la caché no se considerara vencida
        assertThat(rest.server.requestCount).isEqualTo(1)
    }

    @Test
    fun whenTheSavedGenresAreCorrupt_theNetworkIsUsedAndTheRowIsRepaired() = runTest {
        // Given - la caché es reciente: solo se pide la red porque genres_json no se puede leer
        dao.insertMovieDetails(details.toEntity().copy(genresJson = "esto no es json"))
        rest.enqueueJson(details.toJson())

        // When / Then
        testDetails {
            awaitLoading()
            awaitSuccess { assertThat(it).isEqualTo(details) }
            awaitComplete()
        }
        assertThat(dao.getMovieDetails(details.id)?.toDomain()).isEqualTo(details)
    }
}