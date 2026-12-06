package com.alexvicente.moviedb.features.genres.presentation

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.genres.domain.usecase.GetGenresUseCase
import com.alexvicente.moviedb.features.genres.domain.usecase.GetMoviesByGenreUseCase
import com.alexvicente.moviedb.testutil.factories.MovieDetailsFactory
import com.alexvicente.moviedb.testutil.fakes.FakeGenresRepository
import com.alexvicente.moviedb.testutil.fakes.FakeMoviesByGenreRepository
import com.alexvicente.moviedb.testutil.rules.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Estado de géneros y selección. El flujo `movies` (Paging) se prueba aparte, en
 * GenresViewModelMoviesTest.
 *
 * El ViewModel carga los géneros en el init: los tests configuran el fake ANTES de
 * llamar a createViewModel(). Con StandardTestDispatcher, esa carga no se ejecuta
 * hasta advanceUntilIdle().
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GenresViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakeGenresRepository: FakeGenresRepository
    private lateinit var fakeMoviesRepository: FakeMoviesByGenreRepository
    private lateinit var viewModel: GenresViewModel

    // Ids deliberadamente distintos de 1, 2, 3: así no se confunden con índices de lista
    private val genres = listOf(
        MovieDetailsFactory.createGenre(id = 28, name = "Action"),
        MovieDetailsFactory.createGenre(id = 35, name = "Comedy"),
        MovieDetailsFactory.createGenre(id = 18, name = "Drama")
    )

    @Before
    fun setUp() {
        fakeGenresRepository = FakeGenresRepository()
        fakeMoviesRepository = FakeMoviesByGenreRepository()
    }

    private fun createViewModel() {
        viewModel = GenresViewModel(
            GetGenresUseCase(fakeGenresRepository),
            GetMoviesByGenreUseCase(fakeMoviesRepository)
        )
    }

    // ── Estado de géneros ─────────────────────────────────────────────────────

    @Test
    fun whenCreated_initialStateIsLoading() = runTest {
        // When - sin advanceUntilIdle(): la carga del init todavía no se ejecutó
        createViewModel()

        // Then
        assertThat(viewModel.genresState.value).isEqualTo(GenresUiState.Loading)
    }

    @Test
    fun whenGenresLoadSucceeds_emitsSuccessWithGenres() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Success(genres)

        // When
        createViewModel()
        advanceUntilIdle()

        // Then
        assertThat(viewModel.genresState.value).isEqualTo(GenresUiState.Success(genres))
    }

    @Test
    fun whenGenresLoadSucceeds_selectsFirstGenre() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Success(genres)

        // When
        createViewModel()
        advanceUntilIdle()

        // Then - el primero de la lista (28), no el de menor id (18) ni el último
        assertThat(viewModel.currentGenreId).isEqualTo(28)
    }

    // Caracterización: una lista de géneros vacía se trata como éxito (no como error ni
    // como estado vacío) y no selecciona ningún género. Si se decide que la UI debe
    // mostrar algo distinto, este es el test que se actualiza.
    @Test
    fun whenGenresListIsEmpty_emitsSuccessAndSelectsNoGenre() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Success(emptyList())

        // When
        createViewModel()
        advanceUntilIdle()

        // Then
        assertThat(viewModel.genresState.value).isEqualTo(GenresUiState.Success(emptyList()))
        assertThat(viewModel.currentGenreId).isNull()
    }

    @Test
    fun whenGenresLoadFails_emitsErrorAndSelectsNoGenre() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Error(Constants.ERROR_NETWORK)

        // When
        createViewModel()
        advanceUntilIdle()

        // Then - el mensaje llega intacto a la UI
        assertThat(viewModel.genresState.value)
            .isEqualTo(GenresUiState.Error(Constants.ERROR_NETWORK))
        assertThat(viewModel.currentGenreId).isNull()
    }

    @Test
    fun whenViewModelIsCreated_loadsGenresExactlyOnce() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Success(genres)

        // When
        createViewModel()
        advanceUntilIdle()

        // Then
        assertThat(fakeGenresRepository.callCount).isEqualTo(1)
    }

    // ── Selección de género ───────────────────────────────────────────────────

    @Test
    fun whenGenreIsSelected_currentGenreIdUpdates() = runTest {
        // Given - géneros cargados; el género 35 todavía no es el seleccionado
        fakeGenresRepository.result = Resource.Success(genres)
        createViewModel()
        advanceUntilIdle()
        assertThat(viewModel.currentGenreId).isNotEqualTo(35)

        // When
        viewModel.onGenreSelected(35)

        // Then
        assertThat(viewModel.currentGenreId).isEqualTo(35)
    }

    // Caracterización: con la carga de géneros fallida no hay género seleccionado, pero
    // onGenreSelected() igualmente lo fija. La UI no puede llegar a este caso (los chips solo
    // existen con los géneros cargados); se fija porque la API del ViewModel lo permite.
    @Test
    fun whenGenreIsSelectedWithNoPreviousSelection_currentGenreIdUpdates() = runTest {
        // Given - la carga de géneros falló: no hay género seleccionado
        fakeGenresRepository.result = Resource.Error(Constants.ERROR_NETWORK)
        createViewModel()
        advanceUntilIdle()
        assertThat(viewModel.currentGenreId).isNull()

        // When
        viewModel.onGenreSelected(35)

        // Then
        assertThat(viewModel.currentGenreId).isEqualTo(35)
    }

    // ── Reintento ─────────────────────────────────────────────────────────────

    @Test
    fun whenRetryAfterError_emitsLoadingThenSuccessAndSelectsFirstGenre() = runTest {
        // Given - la primera carga falla
        fakeGenresRepository.result = Resource.Error(Constants.ERROR_NETWORK)
        createViewModel()
        advanceUntilIdle()

        viewModel.genresState.test {
            assertThat(awaitItem()).isEqualTo(GenresUiState.Error(Constants.ERROR_NETWORK))

            // When - vuelve la conexión y el usuario reintenta
            fakeGenresRepository.result = Resource.Success(genres)
            viewModel.retry()
            advanceUntilIdle()

            // Then
            assertThat(awaitItem()).isEqualTo(GenresUiState.Loading)
            assertThat(awaitItem()).isEqualTo(GenresUiState.Success(genres))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.currentGenreId).isEqualTo(28)
        assertThat(fakeGenresRepository.callCount).isEqualTo(2)
    }

    @Test
    fun whenRetryFailsAgain_returnsToErrorAfterLoading() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Error(Constants.ERROR_NETWORK)
        createViewModel()
        advanceUntilIdle()

        viewModel.genresState.test {
            assertThat(awaitItem()).isEqualTo(GenresUiState.Error(Constants.ERROR_NETWORK))

            // When - sigue sin conexión
            viewModel.retry()
            advanceUntilIdle()

            // Then - se ve el Loading del reintento, y vuelve el Error
            assertThat(awaitItem()).isEqualTo(GenresUiState.Loading)
            assertThat(awaitItem()).isEqualTo(GenresUiState.Error(Constants.ERROR_NETWORK))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(fakeGenresRepository.callCount).isEqualTo(2)
    }

    @Test
    fun whenRetryIsCalledWithoutError_doesNothing() = runTest {
        // Given - géneros cargados correctamente
        fakeGenresRepository.result = Resource.Success(genres)
        createViewModel()
        advanceUntilIdle()

        // When
        viewModel.retry()
        advanceUntilIdle()

        // Then - ni recarga ni parpadeo de estado
        assertThat(fakeGenresRepository.callCount).isEqualTo(1)
        assertThat(viewModel.genresState.value).isEqualTo(GenresUiState.Success(genres))
    }
}