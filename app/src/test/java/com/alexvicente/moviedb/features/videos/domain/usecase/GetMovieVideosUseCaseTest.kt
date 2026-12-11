package com.alexvicente.moviedb.features.videos.domain.usecase

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.alexvicente.moviedb.testutil.extensions.awaitError
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.ResourceFactory
import com.alexvicente.moviedb.testutil.factories.VideoFactory
import com.alexvicente.moviedb.testutil.fakes.FakeVideosRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * Contrato propio del use case: valida el id (<= 0 es inválido), delega en el repositorio,
 * deja pasar Loading y Error, y en Success filtra (filterOfficial) y ordena por
 * official -> trailer -> nombre ascendente.
 *
 * FakeVideosRepository registra el id en getMovieVideos(), que se llama al invocar el use
 * case (no al colectar). Su flow no tiene replay: se colecta (Turbine) ANTES de emitir.
 * Los datos de cada test de orden están hechos para que solo un criterio pueda explicar
 * el resultado esperado.
 */
class GetMovieVideosUseCaseTest {

    private lateinit var fakeRepository: FakeVideosRepository
    private lateinit var useCase: GetMovieVideosUseCase

    // No oficial, pero trailer y con el nombre que iría primero: solo `official` lo manda atrás
    private val unofficialTrailer = VideoFactory.createVideo(
        id = "unofficial-trailer", name = "A Trailer",
        type = Video.TYPE_TRAILER, official = false
    )
    private val officialClip = VideoFactory.createVideo(
        id = "official-clip", name = "Z Clip",
        type = Video.TYPE_CLIP, official = true
    )

    @Before
    fun setUp() {
        fakeRepository = FakeVideosRepository()
        useCase = GetMovieVideosUseCase(fakeRepository)
    }

    // Emite `emitted` por el flow del fake y devuelve lo que sale del use case
    private suspend fun collectSuccess(
        source: Flow<Resource<List<Video>>>,
        emitted: List<Video>
    ): List<Video> {
        var result: List<Video> = emptyList()
        source.test {
            val upstream = fakeRepository.flowFor(MOVIE_ID)
            assertThat(upstream.subscriptionCount.value).isEqualTo(1)
            upstream.emit(Resource.Success(emitted))
            awaitSuccess { data -> result = data }
            cancelAndIgnoreRemainingEvents()
        }
        return result
    }

    // ── Validación de id y delegación ─────────────────────────────────────────

    @Test
    fun whenMovieIdIsValid_requestsThatIdFromRepository() {
        // When
        useCase(MOVIE_ID)

        // Then
        assertThat(fakeRepository.requestedIds).containsExactly(MOVIE_ID)
    }

    // Frontera: el 1 es el menor id válido
    @Test
    fun whenMovieIdIsOne_reachesRepository() {
        // When
        useCase(1)

        // Then
        assertThat(fakeRepository.requestedIds).containsExactly(1)
    }

    @Test
    fun whenMovieIdIsZero_emitsInvalidIdErrorWithoutCallingRepository() = runTest {
        // When / Then
        useCase(0).test {
            awaitError { message ->
                assertThat(message).isEqualTo(Constants.ERROR_INVALID_ID)
            }
            awaitComplete()
        }
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    @Test
    fun whenMovieIdIsNegative_emitsInvalidIdError() = runTest {
        // When / Then
        useCase(-5).test {
            awaitError { message ->
                assertThat(message).isEqualTo(Constants.ERROR_INVALID_ID)
            }
            awaitComplete()
        }
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    // ── Loading y Error pasan sin cambios ─────────────────────────────────────

    @Test
    fun whenRepositoryEmitsLoading_passesItThrough() = runTest {
        // When / Then
        useCase(MOVIE_ID).test {
            val upstream = fakeRepository.flowFor(MOVIE_ID)
            assertThat(upstream.subscriptionCount.value).isEqualTo(1)

            upstream.emit(ResourceFactory.loading())

            awaitLoading()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenRepositoryEmitsError_passesTheMessageThrough() = runTest {
        // When / Then
        useCase(MOVIE_ID).test {
            val upstream = fakeRepository.flowFor(MOVIE_ID)
            assertThat(upstream.subscriptionCount.value).isEqualTo(1)

            upstream.emit(Resource.Error(Constants.ERROR_NETWORK))

            awaitError { message -> assertThat(message).isEqualTo(Constants.ERROR_NETWORK) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ── Orden: official -> trailer -> nombre ascendente ───────────────────────

    @Test
    fun whenSuccess_officialVideosComeBeforeUnofficial() = runTest {
        // When - sin filtrar, para que el no oficial siga en la lista
        val result = collectSuccess(
            useCase(MOVIE_ID, filterOfficial = false),
            listOf(unofficialTrailer, officialClip)
        )

        // Then - el clip oficial gana al trailer no oficial: ni el tipo ni el nombre lo explican
        assertThat(result.map { it.id })
            .containsExactly("official-clip", "unofficial-trailer").inOrder()
    }

    @Test
    fun whenSuccess_trailersComeBeforeOtherTypes() = runTest {
        // Given - los dos oficiales; el clip tiene el nombre que iría primero
        val clip = VideoFactory.createVideo(
            id = "clip", name = "A Clip", type = Video.TYPE_CLIP, official = true
        )
        val trailer = VideoFactory.createVideo(
            id = "trailer", name = "Z Trailer", type = Video.TYPE_TRAILER, official = true
        )

        // When
        val result = collectSuccess(useCase(MOVIE_ID), listOf(clip, trailer))

        // Then - solo el criterio de tipo pone el trailer delante
        assertThat(result.map { it.id }).containsExactly("trailer", "clip").inOrder()
    }

    @Test
    fun whenSuccess_sameOfficialAndType_sortedByNameAscending() = runTest {
        // Given - mismo official y tipo; llegan en orden descendente
        val zeta = VideoFactory.createVideo(id = "zeta", name = "Zeta")
        val alpha = VideoFactory.createVideo(id = "alpha", name = "Alpha")

        // When
        val result = collectSuccess(useCase(MOVIE_ID), listOf(zeta, alpha))

        // Then
        assertThat(result.map { it.id }).containsExactly("alpha", "zeta").inOrder()
    }

    // ── Filtro filterOfficial ─────────────────────────────────────────────────

    @Test
    fun whenFilterOfficialIsTrue_unofficialVideosAreRemoved() = runTest {
        // When
        val result = collectSuccess(
            useCase(MOVIE_ID, filterOfficial = true),
            listOf(unofficialTrailer, officialClip)
        )

        // Then
        assertThat(result.map { it.id }).containsExactly("official-clip")
    }

    // Sin orden: el orden ya lo protegen los tests de arriba
    @Test
    fun whenFilterOfficialIsNotSet_unofficialVideosAreKept() = runTest {
        // When - sin pasar filterOfficial: se usa su valor por defecto
        val result = collectSuccess(
            useCase(MOVIE_ID),
            listOf(unofficialTrailer, officialClip)
        )

        // Then
        assertThat(result.map { it.id })
            .containsExactly("official-clip", "unofficial-trailer")
    }

    private companion object {
        const val MOVIE_ID = 42
    }
}