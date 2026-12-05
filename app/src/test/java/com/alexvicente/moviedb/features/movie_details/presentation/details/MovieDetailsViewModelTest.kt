package com.alexvicente.moviedb.features.movie_details.presentation.details

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.movie_details.domain.usecase.GetMovieDetailsUseCase
import com.alexvicente.moviedb.testutil.factories.MovieDetailsFactory
import com.alexvicente.moviedb.testutil.fakes.FakeMovieDetailsRepository
import com.alexvicente.moviedb.testutil.rules.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * FakeMovieDetailsRepository crea un MutableSharedFlow por id: el test decide qué se emite
 * y cuándo. Ese flow no tiene replay, así que hay que dejar que el ViewModel empiece a
 * colectar (advanceUntilIdle) ANTES de emitir.
 *
 * `flowFor(id).subscriptionCount` dice cuántos collectors siguen vivos para ese id.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MovieDetailsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakeRepository: FakeMovieDetailsRepository
    private lateinit var viewModel: MovieDetailsViewModel

    private val inception = MovieDetailsFactory.createMovieDetails(id = 1, title = "Inception")
    private val interstellar =
        MovieDetailsFactory.createMovieDetails(id = 2, title = "Interstellar")

    @Before
    fun setUp() {
        fakeRepository = FakeMovieDetailsRepository()
        viewModel = MovieDetailsViewModel(GetMovieDetailsUseCase(fakeRepository))
    }

    // ── Estado inicial y petición ─────────────────────────────────────────────

    @Test
    fun initialState_isIdle() = runTest {
        assertThat(viewModel.uiState.value).isEqualTo(MovieDetailsUiState.Idle)
    }

    @Test
    fun whenLoadMovieDetailsCalled_requestsRepositoryWithThatId() = runTest {
        viewModel.loadMovieDetails(99)
        advanceUntilIdle()

        assertThat(fakeRepository.requestedIds).containsExactly(99)
    }

    // ── Traducción de Resource a UiState ──────────────────────────────────────

    @Test
    fun whenRepositoryEmitsLoadingThenSuccess_uiStateFollows() = runTest {
        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(MovieDetailsUiState.Idle)

            viewModel.loadMovieDetails(1)
            advanceUntilIdle() // el ViewModel empieza a colectar

            fakeRepository.flowFor(1).emit(Resource.Loading())
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo(MovieDetailsUiState.Loading)

            fakeRepository.flowFor(1).emit(Resource.Success(inception))
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo(MovieDetailsUiState.Success(inception))

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenRepositoryEmitsError_uiStateIsErrorWithMessage() = runTest {
        viewModel.loadMovieDetails(1)
        advanceUntilIdle()

        fakeRepository.flowFor(1).emit(Resource.Error(Constants.ERROR_NETWORK))
        advanceUntilIdle()

        // El mensaje llega intacto a la UI
        assertThat(viewModel.uiState.value)
            .isEqualTo(MovieDetailsUiState.Error(Constants.ERROR_NETWORK))
    }

    @Test
    fun whenMovieIdIsInvalid_emitsErrorAndSkipsRepository() = runTest {
        // Un id <= 0 lo intercepta el UseCase antes de llegar al repositorio
        viewModel.loadMovieDetails(0)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value)
            .isEqualTo(MovieDetailsUiState.Error(Constants.ERROR_INVALID_ID))
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    // ── Cancelación de cargas anteriores ──────────────────────────────────────

    // Si el usuario pasa de la película 1 a la 2 y la respuesta de la 1 llega tarde, no debe
    // pisar el estado de la 2.
    @Test
    fun whenAnotherMovieIsLoaded_previousMovieResponseIsIgnored() = runTest {
        // Given - se pide la película 1 y, antes de que responda, la 2
        viewModel.loadMovieDetails(1)
        advanceUntilIdle()
        viewModel.loadMovieDetails(2)
        advanceUntilIdle()

        // When - responde la 2 (la actual)...
        fakeRepository.flowFor(2).emit(Resource.Success(interstellar))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(MovieDetailsUiState.Success(interstellar))

        // ...y después responde, tarde, la 1
        fakeRepository.flowFor(1).emit(Resource.Success(inception))
        advanceUntilIdle()

        // Then - el estado sigue siendo el de la película 2
        assertThat(viewModel.uiState.value).isEqualTo(MovieDetailsUiState.Success(interstellar))
    }

    // El mismo comportamiento visto por el mecanismo: el collector de la película 1 se cancela.
    @Test
    fun whenAnotherMovieIsLoaded_previousCollectorIsCancelled() = runTest {
        viewModel.loadMovieDetails(1)
        advanceUntilIdle()
        viewModel.loadMovieDetails(2)
        advanceUntilIdle()

        assertThat(fakeRepository.flowFor(1).subscriptionCount.value).isEqualTo(0)
        assertThat(fakeRepository.flowFor(2).subscriptionCount.value).isEqualTo(1)
    }

    // El caso realista: el ViewModel sobrevive a la recreación de la vista y la misma película
    // se pide otra vez. No deben quedar dos collectors sobre el mismo flow.
    @Test
    fun whenSameMovieIsLoadedTwice_onlyOneCollectorStaysActive() = runTest {
        viewModel.loadMovieDetails(1)
        advanceUntilIdle()
        viewModel.loadMovieDetails(1)
        advanceUntilIdle()

        assertThat(fakeRepository.flowFor(1).subscriptionCount.value).isEqualTo(1)
    }
}
