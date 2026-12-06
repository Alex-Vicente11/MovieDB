package com.alexvicente.moviedb.features.videos.presentation.videos

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.alexvicente.moviedb.features.videos.domain.usecase.GetMovieVideosUseCase
import com.alexvicente.moviedb.testutil.factories.VideoFactory
import com.alexvicente.moviedb.testutil.fakes.FakeVideosRepository
import com.alexvicente.moviedb.testutil.rules.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * ViewModel + GetMovieVideosUseCase reales, repositorio falso. El ViewModel filtra por
 * YouTube y reordena; el UseCase ordena antes por oficial, trailer y nombre. Como el sort
 * es estable, lo que el ViewModel deja empatado conserva el orden del UseCase.
 *
 * FakeVideosRepository crea un MutableSharedFlow por id, sin replay: hay que dejar que el
 * ViewModel empiece a colectar (advanceUntilIdle) ANTES de emitir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VideosViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakeRepository: FakeVideosRepository
    private lateinit var viewModel: VideosViewModel

    @Before
    fun setUp() {
        fakeRepository = FakeVideosRepository()
        viewModel = VideosViewModel(GetMovieVideosUseCase(fakeRepository))
    }

    // Pide los videos de una película y deja que el repositorio responda con `resource`
    private suspend fun TestScope.loadAndEmit(movieId: Int, resource: Resource<List<Video>>) {
        viewModel.loadVideos(movieId)
        advanceUntilIdle() // el ViewModel empieza a colectar
        fakeRepository.flowFor(movieId).emit(resource)
        advanceUntilIdle()
    }

    private fun successIds(): List<String> {
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(VideosUiState.Success::class.java)
        return (state as VideosUiState.Success).videos.map { it.id }
    }

    // ── Estado inicial y petición ─────────────────────────────────────────────

    @Test
    fun initialState_isIdle() = runTest {
        assertThat(viewModel.uiState.value).isEqualTo(VideosUiState.Idle)
    }

    @Test
    fun whenLoadVideosCalled_requestsRepositoryWithThatId() = runTest {
        viewModel.loadVideos(99)
        advanceUntilIdle()

        assertThat(fakeRepository.requestedIds).containsExactly(99)
    }

    // ── Traducción de Resource a UiState ──────────────────────────────────────

    @Test
    fun whenRepositoryEmitsLoading_uiStateIsLoading() = runTest {
        loadAndEmit(1, Resource.Loading())

        assertThat(viewModel.uiState.value).isEqualTo(VideosUiState.Loading)
    }

    @Test
    fun whenRepositoryEmitsError_uiStateIsErrorWithMessage() = runTest {
        loadAndEmit(1, Resource.Error(Constants.ERROR_NETWORK))

        // El mensaje llega intacto a la UI
        assertThat(viewModel.uiState.value)
            .isEqualTo(VideosUiState.Error(Constants.ERROR_NETWORK))
    }

    @Test
    fun whenMovieIdIsInvalid_emitsErrorAndSkipsRepository() = runTest {
        // Un id <= 0 lo intercepta el UseCase antes de llegar al repositorio
        viewModel.loadVideos(0)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value)
            .isEqualTo(VideosUiState.Error(Constants.ERROR_INVALID_ID))
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    // ── Filtro por YouTube y estado Empty ─────────────────────────────────────

    @Test
    fun whenRepositoryReturnsEmptyList_uiStateIsEmpty() = runTest {
        loadAndEmit(1, Resource.Success(emptyList()))

        assertThat(viewModel.uiState.value).isEqualTo(VideosUiState.Empty)
    }

    @Test
    fun whenThereAreNoYoutubeVideos_uiStateIsEmpty() = runTest {
        // Given - solo hay videos de otro sitio
        val vimeo = VideoFactory.createVideo(id = "vimeo", site = "Vimeo")

        // When
        loadAndEmit(1, Resource.Success(listOf(vimeo)))

        // Then
        assertThat(viewModel.uiState.value).isEqualTo(VideosUiState.Empty)
    }

    @Test
    fun whenVideosMixSites_onlyYoutubeVideosAreKeptIgnoringCase() = runTest {
        // Given
        val youtube = VideoFactory.createVideo(id = "yt", site = "YouTube")
        val youtubeLower = VideoFactory.createVideo(id = "yt-lower", site = "youtube")
        val vimeo = VideoFactory.createVideo(id = "vimeo", site = "Vimeo")

        // When
        loadAndEmit(1, Resource.Success(listOf(vimeo, youtube, youtubeLower)))

        // Then
        assertThat(successIds()).containsExactly("yt", "yt-lower")
    }

    // ── Orden ─────────────────────────────────────────────────────────────────
    // Nota: en el ViewModel, los criterios isOfficialTrailer() y official son redundantes
    // para este orden: un trailer oficial ya gana por los demás criterios, y el UseCase ya
    // ordena por official antes (el sort es estable). Neutralizarlos no cambia el resultado.
    // El orden real depende de isTrailer, isTeaser y del desempate por nombre del UseCase.

    @Test
    fun whenVideosHaveDifferentTypes_theyAreSortedByRelevance() = runTest {
        // Given - ids únicos y todos los criterios distintos entre sí
        val clip = VideoFactory.createVideo(
            id = "clip", key = "k1", name = "Clip",
            type = Video.TYPE_CLIP, official = false
        )
        val teaser = VideoFactory.createVideo(
            id = "teaser", key = "k2", name = "Teaser",
            type = Video.TYPE_TEASER, official = true
        )
        val fanTrailer = VideoFactory.createVideo(
            id = "fan-trailer", key = "k3", name = "Fan Trailer",
            type = Video.TYPE_TRAILER, official = false
        )
        val officialTrailer = VideoFactory.createVideo(
            id = "official-trailer", key = "k4", name = "Official Trailer",
            type = Video.TYPE_TRAILER, official = true
        )
        val featurette = VideoFactory.createVideo(
            id = "featurette", key = "k5", name = "Making of",
            type = Video.TYPE_FEATURETTE, official = true
        )

        // When
        loadAndEmit(1, Resource.Success(listOf(clip, teaser, fanTrailer, officialTrailer, featurette)))

        // Then - trailer oficial, trailer, teaser, otros oficiales, otros
        assertThat(successIds()).containsExactly(
            "official-trailer", "fan-trailer", "teaser", "featurette", "clip"
        ).inOrder()
    }

    @Test
    fun whenVideosTieOnType_theyAreSortedByNameAscending() = runTest {
        // Given - dos clips oficiales: empatan en todos los criterios del ViewModel
        val clipB = VideoFactory.createVideo(
            id = "clip-b", key = "k1", name = "B Clip",
            type = Video.TYPE_CLIP, official = true
        )
        val clipA = VideoFactory.createVideo(
            id = "clip-a", key = "k2", name = "A Clip",
            type = Video.TYPE_CLIP, official = true
        )

        // When
        loadAndEmit(1, Resource.Success(listOf(clipB, clipA)))

        // Then - el desempate lo pone el UseCase: por nombre ascendente
        assertThat(successIds()).containsExactly("clip-a", "clip-b").inOrder()
    }

    // ── Cancelación de cargas anteriores ──────────────────────────────────────

    // Si el usuario pasa de la película 1 a la 2 y la respuesta de la 1 llega tarde, no debe
    // pisar la lista de la 2.
    @Test
    fun whenAnotherMovieIsLoaded_previousMovieResponseIsIgnored() = runTest {
        // Given - se pide la película 1 y, antes de que responda, la 2
        val videoOfFirst = VideoFactory.createVideo(id = "of-first", key = "k1")
        val videoOfSecond = VideoFactory.createVideo(id = "of-second", key = "k2")
        viewModel.loadVideos(1)
        advanceUntilIdle()
        viewModel.loadVideos(2)
        advanceUntilIdle()

        // When - responde la 2 (la actual)...
        fakeRepository.flowFor(2).emit(Resource.Success(listOf(videoOfSecond)))
        advanceUntilIdle()
        assertThat(successIds()).containsExactly("of-second")

        // ...y después responde, tarde, la 1
        fakeRepository.flowFor(1).emit(Resource.Success(listOf(videoOfFirst)))
        advanceUntilIdle()

        // Then - la lista sigue siendo la de la película 2
        assertThat(successIds()).containsExactly("of-second")
    }

    // El mismo comportamiento visto por el mecanismo: el collector de la película 1 se cancela.
    @Test
    fun whenAnotherMovieIsLoaded_previousCollectorIsCancelled() = runTest {
        viewModel.loadVideos(1)
        advanceUntilIdle()
        viewModel.loadVideos(2)
        advanceUntilIdle()

        assertThat(fakeRepository.flowFor(1).subscriptionCount.value).isEqualTo(0)
        assertThat(fakeRepository.flowFor(2).subscriptionCount.value).isEqualTo(1)
    }

    // El caso realista: el ViewModel sobrevive a la recreación de la vista y la misma película
    // se pide otra vez. No deben quedar dos collectors sobre el mismo flow.
    @Test
    fun whenSameMovieIsLoadedTwice_onlyOneCollectorStaysActive() = runTest {
        viewModel.loadVideos(1)
        advanceUntilIdle()
        viewModel.loadVideos(1)
        advanceUntilIdle()

        assertThat(fakeRepository.flowFor(1).subscriptionCount.value).isEqualTo(1)
    }
}