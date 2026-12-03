package com.alexvicente.moviedb.features.genres.presentation

import androidx.paging.testing.asSnapshot
import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.genres.domain.usecase.GetGenresUseCase
import com.alexvicente.moviedb.features.genres.domain.usecase.GetMoviesByGenreUseCase
import com.alexvicente.moviedb.testutil.factories.MovieDetailsFactory
import com.alexvicente.moviedb.testutil.factories.MovieFactory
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
 * Flujo `movies` del ViewModel: selectedGenreId -> filterNotNull -> flatMapLatest -> cachedIn.
 *
 * Detalles que condicionan cómo se escriben estos tests:
 *  - `cachedIn(viewModelScope)` arranca de forma perezosa: el repositorio NO se consulta
 *    hasta que alguien colecta `movies`. Por eso los tests colectan (asSnapshot o Turbine)
 *    antes de cambiar de género o de comprobar que no se pidió nada.
 *  - `asSnapshot()` devuelve la lista de películas cargada en el PagingData más reciente.
 *  - Mientras el ViewModel vive, el flujo sigue activo tras el asSnapshot: un cambio de
 *    género vuelve a consultar el repositorio.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GenresViewModelMoviesTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakeGenresRepository: FakeGenresRepository
    private lateinit var fakeMoviesRepository: FakeMoviesByGenreRepository
    private lateinit var viewModel: GenresViewModel

    private val action = MovieDetailsFactory.createGenre(id = 28, name = "Action")
    private val comedy = MovieDetailsFactory.createGenre(id = 35, name = "Comedy")

    // Tamaños distintos (2 y 3) para que no se confundan
    private val actionMovies = MovieFactory.createMovieList(2)
    private val comedyMovies = MovieFactory.createMovieList(3)

    @Before
    fun setUp() {
        fakeGenresRepository = FakeGenresRepository().apply {
            result = Resource.Success(listOf(action, comedy))
        }
        fakeMoviesRepository = FakeMoviesByGenreRepository().apply {
            moviesByGenre = mapOf(28 to actionMovies, 35 to comedyMovies)
        }
    }

    private fun createViewModel() {
        viewModel = GenresViewModel(
            GetGenresUseCase(fakeGenresRepository),
            GetMoviesByGenreUseCase(fakeMoviesRepository)
        )
    }

    @Test
    fun whenGenresLoad_moviesOfFirstGenreAreShown() = runTest {
        // Given
        createViewModel()
        advanceUntilIdle()

        // When
        val movies = viewModel.movies.asSnapshot()

        // Then - se pidió el género 28 con el idioma por defecto del UseCase
        assertThat(movies).containsExactlyElementsIn(actionMovies).inOrder()
        assertThat(fakeMoviesRepository.requested).containsExactly(28 to "es-MX")
    }

    @Test
    fun whenAnotherGenreIsSelected_moviesOfNewGenreAreShown() = runTest {
        // Given - películas del primer género ya colectadas
        createViewModel()
        advanceUntilIdle()
        assertThat(viewModel.movies.asSnapshot()).containsExactlyElementsIn(actionMovies).inOrder()

        // When
        viewModel.onGenreSelected(35)
        advanceUntilIdle()

        // Then - flatMapLatest consultó el nuevo género y el PagingData más reciente es el suyo
        assertThat(viewModel.movies.asSnapshot()).containsExactlyElementsIn(comedyMovies).inOrder()
        assertThat(fakeMoviesRepository.requested)
            .containsExactly(28 to "es-MX", 35 to "es-MX").inOrder()
    }

    // Nota: el `if (_selectedGenreId.value != genreId)` del ViewModel es redundante para este
    // comportamiento: un StateFlow ignora por sí mismo un valor igual al actual. Este test
    // fija el contrato (no hay consulta nueva); quitar el `if` no lo rompe.
    @Test
    fun whenSameGenreIsSelectedAgain_noNewRequestIsMade() = runTest {
        // Given
        createViewModel()
        advanceUntilIdle()
        assertThat(viewModel.movies.asSnapshot()).containsExactlyElementsIn(actionMovies).inOrder()

        // When
        viewModel.onGenreSelected(28)
        advanceUntilIdle()

        // Then
        assertThat(fakeMoviesRepository.requested).containsExactly(28 to "es-MX")
    }

    @Test
    fun whenGenresLoadFails_noMoviesAreRequested() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Error(Constants.ERROR_NETWORK)
        createViewModel()

        // When / Then - sin género seleccionado, `movies` no emite nada
        viewModel.movies.test {
            advanceUntilIdle()
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(fakeMoviesRepository.requested).isEmpty()
    }

    @Test
    fun whenGenresListIsEmpty_noMoviesAreRequested() = runTest {
        // Given
        fakeGenresRepository.result = Resource.Success(emptyList())
        createViewModel()

        // When / Then - una lista vacía no selecciona género: `movies` no emite nada
        viewModel.movies.test {
            advanceUntilIdle()
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(fakeMoviesRepository.requested).isEmpty()
    }
}