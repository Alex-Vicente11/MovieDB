package com.alexvicente.moviedb.features.videos.data.repository

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.local.dao.VideosDao
import com.alexvicente.moviedb.core.data.local.entity.VideoEntity
import com.alexvicente.moviedb.core.data.util.AppError
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.videos.data.remote.api.VideosApi
import com.alexvicente.moviedb.features.videos.data.remote.dto.VideoDto
import com.alexvicente.moviedb.features.videos.data.remote.dto.VideoResponseDto
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.VideoFactory
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * La API y el DAO son mockk estrictos (sin relaxed): una llamada sin stub lanza MockKException,
 * asi que un test falla si el repositorio usa el id equivocado o llama a algo que no debe.
 *
 * El comportamiento ante CancellationException se prueba en un commit aparte.
 */
class VideosRepositoryImplTest {

    private lateinit var api: VideosApi
    private lateinit var dao: VideosDao
    private lateinit var repository: VideosRepositoryImpl

    private val movieId = 550

    @Before
    fun setUp() {
        api = mockk()
        dao = mockk()
        repository = VideosRepositoryImpl(api, dao)
    }

    // Helpers: los tres modelos describen el mismo video con los mismos valores

    private fun entity(
        id: String,
        key: String,
        name: String,
        official: Boolean = true,
        type: String = Video.TYPE_TRAILER,
        size: Int = 1080
    ) = VideoEntity(
        id = id,
        movieId = movieId,
        name = name,
        key = key,
        site = "YouTube",
        type = type,
        official = official,
        publishedAt = "2025-02-14T16:00:07.000Z",
        size = size,
        iso6391 = "es",
        iso31661 = "MX",
        cachedAt = 0L
    )

    private fun dto(
        id: String,
        key: String,
        name: String,
        official: Boolean = true,
        type: String = Video.TYPE_TRAILER,
        size: Int = 1080
    ) = VideoDto(
        language = "es",
        country = "MX",
        name = name,
        key = key,
        site = "YouTube",
        size = size,
        type = type,
        official = official,
        publishedAt = "2025-02-14T16:00:07.000Z",
        id = id
    )

    private fun video(
        id: String,
        key: String,
        name: String,
        official: Boolean = true,
        type: String = Video.TYPE_TRAILER,
        size: Int = 1080
    ) = VideoFactory.createVideo(
        id = id,
        key = key,
        name = name,
        site = "YouTube",
        size = size,
        type = type,
        official = official,
        publishedAt = "2025-02-14T16:00:07.000Z",
        language = "es",
        country = "MX"
    )

    private fun response(vararg results: VideoDto) =
        VideoResponseDto(id = movieId, results = results.toList())

    // Tests: hay videos en cache

    @Test
    fun whenCacheHasVideos_emitsThemInDaoOrderWithoutCallingApi() = runTest {
        // Given - ids fuera de orden alfabetico: el orden lo decide el DAO.
        // Caracterización: con cachedAt = 0L (1970) la cache de videos no caduca ni se refresca
        coEvery { dao.getVideosByMovieId(movieId) } returns listOf(
            entity(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720),
            entity(id = "a", key = "ka", name = "Trailer")
        )

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            awaitSuccess { videos ->
                assertThat(videos).containsExactly(
                    video(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720),
                    video(id = "a", key = "ka", name = "Trailer")
                ).inOrder()
            }
            awaitComplete()
        }

        coVerify(exactly = 0) { api.getMovieVideos(any(), any()) }
        coVerify(exactly = 0) { dao.insertVideos(any()) }
    }

    // Tests: cache vacio, se consulta la API

    @Test
    fun whenCacheIsEmpty_fetchesFromApiAndEmitsMappedVideos() = runTest {
        // Given - el primer nombre trae espacios: el mapeo del dominio los recorta
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } returns response(
            dto(id = "a", key = "ka", name = "  Trailer  "),
            dto(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720)
        )
        coEvery { dao.insertVideos(any()) } just Runs

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            awaitSuccess { videos ->
                assertThat(videos).containsExactly(
                    video(id = "a", key = "ka", name = "Trailer"),
                    video(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720)
                ).inOrder()
            }
            awaitComplete()
        }

        coVerify(exactly = 1) { api.getMovieVideos(movieId, any()) }
    }

    @Test
    fun whenCacheIsEmpty_savesTheFetchedVideosWithTheMovieId() = runTest {
        // Given
        val saved = slot<List<VideoEntity>>()
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } returns response(
            dto(id = "a", key = "ka", name = "  Trailer  "),
            dto(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720)
        )
        coEvery { dao.insertVideos(capture(saved)) } just Runs

        // When
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            awaitSuccess()
            awaitComplete()
        }

        // Then - cachedAt es System.currentTimeMillis(): no es determinista, se compara el resto
        coVerify(exactly = 1) { dao.insertVideos(any()) }
        assertThat(saved.captured.map { it.copy(cachedAt = 0L) }).containsExactly(
            entity(id = "a", key = "ka", name = "Trailer"),
            entity(id = "b", key = "kb", name = "Teaser", official = false, type = Video.TYPE_TEASER, size = 720)
        ).inOrder()
    }

    @Test
    fun whenApiReturnsNoVideos_emitsSuccessWithEmptyList() = runTest {
        // Given
        // Caracterización: una lista vacia es un resultado valido, no un error
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } returns response()
        coEvery { dao.insertVideos(any()) } just Runs

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            awaitSuccess { videos -> assertThat(videos).isEmpty() }
            awaitComplete()
        }

        coVerify(exactly = 1) { api.getMovieVideos(movieId, any()) }
    }

    // Tests: cache vacio y la API falla, sin fallback posible

    @Test
    fun whenCacheIsEmptyAndApiFails_emitsMappedErrorAndSavesNothing() = runTest {
        // Given
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } throws IOException("No connection")

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            assertThat(awaitItem()).isEqualTo(
                Resource.Error<List<Video>>(
                    message = Constants.ERROR_NETWORK,
                    error = AppError.Network(Constants.ERROR_NETWORK)
                )
            )
            awaitComplete()
        }

        coVerify(exactly = 0) { dao.insertVideos(any()) }
    }

    // Tests: la API responde bien pero falla guardar

    @Test
    fun whenInsertFailsAfterApiSucceeds_emitsTheFetchedVideos() = runTest {
        // Given - no poder guardar no debe hacer perder la respuesta (saveToCache registra el fallo)
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } returns response(
            dto(id = "a", key = "ka", name = "Trailer")
        )
        coEvery { dao.insertVideos(any()) } throws IllegalStateException("disk full")

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            awaitSuccess { videos ->
                assertThat(videos).containsExactly(video(id = "a", key = "ka", name = "Trailer"))
            }
            awaitComplete()
        }

        coVerify(exactly = 1) { dao.insertVideos(any()) }
    }

    // Tests: cancelacion

    @Test
    fun whenApiIsCancelled_cancellationIsPropagatedToTheCollector() = runTest {
        // Given - el catch relanza CancellationException en lugar de emitirla como Error
        coEvery { dao.getVideosByMovieId(movieId) } returns emptyList()
        coEvery { api.getMovieVideos(movieId, any()) } throws CancellationException("cancelled")

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            assertThat(awaitError()).isInstanceOf(CancellationException::class.java)
        }

        coVerify(exactly = 0) { dao.insertVideos(any()) }
    }

    // Tests: falla la lectura de Room
    // Caracterización: la lectura está fuera del try, así que la excepción llega al colector
    // en lugar de convertirse en Resource.Error, y no se intenta la red.

    @Test
    fun whenReadingTheCacheFails_theExceptionReachesTheCollector() = runTest {
        // Given
        coEvery { dao.getVideosByMovieId(movieId) } throws IllegalStateException("base de datos ilegible")

        // When / Then
        repository.getMovieVideos(movieId).test {
            awaitLoading()
            assertThat(awaitError()).hasMessageThat().isEqualTo("base de datos ilegible")
        }

        coVerify(exactly = 0) { api.getMovieVideos(any(), any()) }
    }
}