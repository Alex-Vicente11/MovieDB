package com.alexvicente.moviedb.features.videos.data.repository

import android.app.Application
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.features.videos.data.remote.api.VideosApi
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.VideoFactory
import com.alexvicente.moviedb.testutil.rules.InMemoryDatabaseRule
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

/**
 * El repositorio con Retrofit y Room reales. Solo prueba lo que un DAO simulado no puede demostrar:
 * que lo guardado en una visita es lo que lee la siguiente, y solo para esa película.
 *
 * La consulta del DAO no lleva ORDER BY, así que no se compara el orden de lo leído de Room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideosRepositoryPersistenceTest {

    @get:Rule
    val rest = MockRestServerRule()

    @get:Rule
    val database = InMemoryDatabaseRule()

    private lateinit var repository: VideosRepositoryImpl

    private val trailer = VideoFactory.createVideo(id = "a", key = "ka", name = "Tráiler")
    private val teaser = VideoFactory.createVideo(
        id = "b", key = "kb", name = "Adelanto", type = Video.TYPE_TEASER, size = 720, official = false
    )

    // Queda en cola como respuesta de más: solo llega si una visita pide la red cuando no debe
    private val unexpected = VideoFactory.createVideo(id = "x", key = "kx", name = "Petición de más")

    @Before
    fun setUp() {
        repository = VideosRepositoryImpl(rest.api(VideosApi::class.java), database.db.videosDao())
    }

    // Los 3 segundos que Turbine espera por defecto son pocos para una conexión real en un CI lento.
    private suspend fun testVideos(
        movieId: Int,
        validate: suspend TurbineTestContext<Resource<List<Video>>>.() -> Unit
    ) = repository.getMovieVideos(movieId).test(timeout = 15.seconds, validate = validate)

    private fun enqueueVideos(vararg videos: Video) {
        rest.enqueueJson("""{"id": 1, "results": [${videos.joinToString { it.toJson() }}]}""")
    }

    private fun Video.toJson() = """
        {"id": "$id", "name": "$name", "key": "$key", "site": "$site", "type": "$type",
         "official": $official, "published_at": "$publishedAt", "size": $size,
         "iso_639_1": "$language", "iso_3166_1": "$country"}
    """.trimIndent()

    @Test
    fun whenVideosComeFromTheNetwork_theNextVisitReadsTheSameOnesFromRoom() = runTest {
        // Given
        enqueueVideos(trailer, teaser)
        enqueueVideos(unexpected)

        // When / Then - primera visita: red
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(trailer, teaser) }
            awaitComplete()
        }

        // When / Then - segunda visita: solo Room
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(trailer, teaser) }
            awaitComplete()
        }
        assertThat(rest.server.requestCount).isEqualTo(1)
    }

    // Caracterización: una lista vacía no deja ninguna fila, así que cada visita vuelve a pedir la red
    @Test
    fun whenTheMovieHasNoVideos_theNextVisitAsksTheNetworkAgain() = runTest {
        // Given
        enqueueVideos()
        enqueueVideos(trailer)

        // When / Then - primera visita: la red responde sin videos
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).isEmpty() }
            awaitComplete()
        }

        // When / Then - segunda visita: otra vez la red
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(trailer) }
            awaitComplete()
        }
        assertThat(rest.server.requestCount).isEqualTo(2)
    }

    @Test
    fun whenTwoMoviesAreVisited_eachOneKeepsItsOwnVideos() = runTest {
        // Given
        enqueueVideos(trailer)
        enqueueVideos(teaser)
        enqueueVideos(unexpected)

        // When / Then - la segunda película pide la red aunque ya haya videos de la primera
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(trailer) }
            awaitComplete()
        }
        testVideos(movieId = 27205) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(teaser) }
            awaitComplete()
        }

        // When / Then - al volver a la primera, Room devuelve solo los suyos
        testVideos(movieId = 550) {
            awaitLoading()
            awaitSuccess { assertThat(it).containsExactly(trailer) }
            awaitComplete()
        }
        assertThat(rest.server.requestCount).isEqualTo(2)
    }
}