package com.alexvicente.moviedb.features.popular_movies.presentation.main

import app.cash.turbine.test
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.popular_movies.domain.usecase.GetPopularMoviesUseCase
import com.alexvicente.moviedb.features.popular_movies.presentation.MainUiState
import com.alexvicente.moviedb.features.search.domain.usecase.SearchMoviesUseCase
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.alexvicente.moviedb.testutil.factories.ResourceFactory
import com.alexvicente.moviedb.testutil.fakes.FakePopularMoviesRepository
import com.alexvicente.moviedb.testutil.fakes.FakeSearchRepository
import com.alexvicente.moviedb.testutil.rules.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Responsabilidad del ViewModel:
 *   - Traducir Resource<List<Movie>> -> MainUiState
 *   - Manejar lista vacía como MainUiState.Empty (solo en searchMovies)
 *   - Mantener un único Job activo: una carga nueva cancela la anterior
 *   - Repetir la última carga con retry(), solo si falló
 *   - Exponer el estado correcto en uiState: StateFlow
 *
 * Herramientas
 *  FakePopularMoviesRepository -> simula la lógica offline-first de getPopularMovies
 *  FakeSearchRepository        -> respuesta configurable por query (también flows lentos)
 *  MainDispatcherRule          -> reemplaza Dispatchers.Main por un StandardTestDispatcher
 *  Turbine                     -> colecta y verifica emisiones del StateFlow
 *
 * ¿Por qué StandardTestDispatcher en lugar de UnconfinedTestDispatcher?
 * StandardTestDispatcher pausa las coroutines hasta que llamamos a advanceUntilIdle().
 * Esto da control preciso sobre cuándo se ejecuta cada coroutine; Unconfined ejecuta
 * todoo de inmediato: más simple, pero con menos control sobre el orden de emisiones.
 *
 * Los dos fakes se crean en cada setUp, así que no hace falta limpiarlos en @After.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    // Reemplaza Dispatchers.Main antes de cada test y lo restaura después.
    // Sin esto, viewModelScope.launch usaría el Main real y fallaría en JVM.
    // runTest toma el scheduler de este dispatcher, por eso advanceUntilIdle() funciona.
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakePopularMoviesRepository: FakePopularMoviesRepository
    private lateinit var fakeSearchRepository: FakeSearchRepository
    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        fakePopularMoviesRepository = FakePopularMoviesRepository()
        fakeSearchRepository = FakeSearchRepository()

        // Los use cases son los reales: así se prueba también la validación de la query
        viewModel = MainViewModel(
            SearchMoviesUseCase(fakeSearchRepository),
            GetPopularMoviesUseCase(fakePopularMoviesRepository)
        )
    }

    // ESTADO INICIAL

    @Test
    fun initialState_isIdle() = runTest {
        // El ViewModel recién creado debe estar en Idle antes de cualquier acción
        assertThat(viewModel.uiState.value).isInstanceOf(MainUiState.Idle::class.java)
    }

    // getPopularMovies - TRADUCCIÓN DE RESOURCE A UISTATE

    @Test
    fun whenGetPopularMoviesCalled_emitsLoadingThenSuccess() = runTest {
        // Given
        fakePopularMoviesRepository.movies = MovieFactory.createMovieList(5)

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.getPopularMovies()

            // advanceUntilIdle() ejecuta todas las coroutines pendientes
            // hasta que no queda trabajo por hacer
            advanceUntilIdle()

            // Loading: traducción de Resource.Loading -> MainUiState.Loading
            assertThat(awaitItem()).isInstanceOf(MainUiState.Loading::class.java)

            // Success: traducción de Resource.Success -> MainUiState.Success
            val success = awaitItem()
            assertThat(success).isInstanceOf(MainUiState.Success::class.java)
            assertThat((success as MainUiState.Success).movies).hasSize(5)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenGetPopularMoviesReturnsError_emitsLoadingThenError() = runTest {
        // Given
        fakePopularMoviesRepository.shouldReturnError = true
        fakePopularMoviesRepository.errorMessage = Constants.ERROR_NETWORK

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.getPopularMovies()
            advanceUntilIdle()

            assertThat(awaitItem()).isInstanceOf(MainUiState.Loading::class.java)

            val error = awaitItem()
            assertThat(error).isInstanceOf(MainUiState.Error::class.java)
            // Verifica que el mensaje llega intacto a la UI
            assertThat((error as MainUiState.Error).message)
                .isEqualTo(Constants.ERROR_NETWORK)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenGetPopularMoviesReturnsOfflineFirstSequence_emitsThreeStates() = runTest {
        // Given - simula la secuencia completa: Loading -> caché -> red
        fakePopularMoviesRepository.shouldEmitCacheFirst = true
        fakePopularMoviesRepository.cachedMovies = MovieFactory.createMovieList(2)
        fakePopularMoviesRepository.movies = MovieFactory.createMovieList(5)

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.getPopularMovies()
            advanceUntilIdle()

            // 1. Loading
            assertThat(awaitItem()).isInstanceOf(MainUiState.Loading::class.java)

            // 2. Success con caché (2 movies)
            val cacheState = awaitItem()
            assertThat(cacheState).isInstanceOf(MainUiState.Success::class.java)
            assertThat((cacheState as MainUiState.Success).movies).hasSize(2)

            // 3. Success con datos frescos (5 movies)
            val freshState = awaitItem()
            assertThat(freshState).isInstanceOf(MainUiState.Success::class.java)
            assertThat((freshState as MainUiState.Success).movies).hasSize(5)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // Caracterización: con la lista de populares vacía el estado es Success(vacío), no Empty
    // (hoy solo la búsqueda emite Empty). Si se decide que Populares también debe mostrar
    // Empty, este es el test que se actualiza.
    @Test
    fun whenGetPopularMoviesReturnsEmptyList_emitsSuccessWithEmptyList() = runTest {
        // Given
        fakePopularMoviesRepository.movies = emptyList()

        // When
        viewModel.getPopularMovies()
        advanceUntilIdle()

        // Then
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(MainUiState.Success::class.java)
        assertThat((state as MainUiState.Success).movies).isEmpty()
    }

    // searchMovies - TRADUCCIÓN DE RESOURCE A UISTATE

    @Test
    fun whenSearchMoviesReturnsResults_emitsLoadingThenSuccess() = runTest {
        // Given
        val movies = MovieFactory.createMovieList(3)
        fakeSearchRepository.result = flowOf(
            ResourceFactory.loading(),
            ResourceFactory.successMovies(movies)
        )

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.searchMovies("Spiderman")
            advanceUntilIdle()

            assertThat(awaitItem()).isInstanceOf(MainUiState.Loading::class.java)

            val success = awaitItem()
            assertThat(success).isInstanceOf(MainUiState.Success::class.java)
            assertThat((success as MainUiState.Success).movies).hasSize(3)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchMoviesReturnsEmptyList_emitsEmpty() = runTest {
        // Given - lista vacía es el único caso donde el ViewModel emite Empty
        // Esta lógica está en el ViewModel, no en el UseCase
        fakeSearchRepository.result = flowOf(ResourceFactory.emptyMovies())

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.searchMovies("xvsatnotfound")
            advanceUntilIdle()

            // El ViewModel convierte Success (emptyList) -> MainUiState.Empty
            assertThat(awaitItem()).isInstanceOf(MainUiState.Empty::class.java)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchMoviesReturnsError_emitsError() = runTest {
        // Given
        fakeSearchRepository.result = flowOf(ResourceFactory.networkError())

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.searchMovies("batman")
            advanceUntilIdle()

            val error = awaitItem()
            assertThat(error).isInstanceOf(MainUiState.Error::class.java)
            assertThat((error as MainUiState.Error).message)
                .isEqualTo(Constants.ERROR_NETWORK)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchQueryIsBlank_emitsErrorFromUseCase() = runTest {
        // Given - un query vacío lo intercepta el UseCase antes de llegar al repositorio

        // When / Then
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.searchMovies("")
            advanceUntilIdle()

            val error = awaitItem()
            assertThat(error).isInstanceOf(MainUiState.Error::class.java)
            assertThat((error as MainUiState.Error).message)
                .isEqualTo(Constants.ERROR_EMPTY_QUERY)

            cancelAndIgnoreRemainingEvents()
        }

        // El repositorio nunca fue consultado
        assertThat(fakeSearchRepository.requested).isEmpty()
    }

    // searchMovies - LA QUERY LLEGA AL REPOSITORIO COMO DEBE

    @Test
    fun whenSearchQueryHasSurroundingSpaces_repositoryReceivesTrimmedQuery() = runTest {
        // Given
        fakeSearchRepository.respondTo(
            "batman",
            flowOf(ResourceFactory.successMovies(MovieFactory.createMovieList(2)))
        )

        // When - ViewModel + UseCase reales: el trim ocurre en el UseCase
        viewModel.searchMovies("  batman  ")
        advanceUntilIdle()

        // Then
        assertThat(fakeSearchRepository.requested).containsExactly("batman")
        assertThat(viewModel.uiState.value).isInstanceOf(MainUiState.Success::class.java)
    }

    @Test
    fun whenSearchQueryHasExactlyTwoChars_reachesRepository() = runTest {
        // Given - 2 caracteres es el mínimo válido (Constants.MIN_SEARCH_LENGTH)
        fakeSearchRepository.result = flowOf(
            ResourceFactory.successMovies(MovieFactory.createMovieList(1))
        )

        // When
        viewModel.searchMovies("ab")
        advanceUntilIdle()

        // Then
        assertThat(fakeSearchRepository.requested).containsExactly("ab")
        assertThat(viewModel.uiState.value).isInstanceOf(MainUiState.Success::class.java)
    }

    // TRANSICIONES ENTRE FUNCIONES

    @Test
    fun whenSearchCalledAfterPopularMovies_stateUpdatesCorrectly() = runTest {
        // Given
        fakePopularMoviesRepository.movies = MovieFactory.createMovieList(5)
        fakeSearchRepository.respondTo(
            "batman",
            flowOf(ResourceFactory.successMovies(MovieFactory.createMovieList(2)))
        )

        // Primera acción: popular movies
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(MainUiState.Idle::class.java)

            viewModel.getPopularMovies()
            advanceUntilIdle()

            assertThat(awaitItem()).isInstanceOf(MainUiState.Loading::class.java)
            assertThat(awaitItem()).isInstanceOf(MainUiState.Success::class.java)

            cancelAndIgnoreRemainingEvents()
        }

        // Segunda acción: search
        // El fake de search solo emite Success - sin Loading intermedio
        // porque ResourceFactory.successMovies() no incluye Loading
        viewModel.uiState.test {
            // Estado actual del StateFlow: Success de popular movies
            assertThat(awaitItem()).isInstanceOf(MainUiState.Success::class.java)

            viewModel.searchMovies("batman")
            advanceUntilIdle()

            // Va directo a Success - el fake no emite Loading
            val searchResult = awaitItem()
            assertThat(searchResult).isInstanceOf(MainUiState.Success::class.java)
            assertThat((searchResult as MainUiState.Success).movies).hasSize(2)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // CANCELACIÓN DE CARGAS EN CURSO (único Job activo)

    @Test
    fun whenPopularRequestedWhileSearchInFlight_searchResultDoesNotOverwritePopular() = runTest {
        // Given - una búsqueda lenta (1 s virtual) y populares inmediatas
        fakeSearchRepository.respondTo("batman", flow {
            delay(1_000)
            emit(ResourceFactory.successMovies(MovieFactory.createMovieList(2)))
        })
        fakePopularMoviesRepository.movies = MovieFactory.createMovieList(5)

        // When - el usuario busca y, antes de la respuesta, vuelve a populares
        viewModel.searchMovies("batman")
        advanceTimeBy(500)
        viewModel.getPopularMovies()
        advanceUntilIdle() // avanza de sobra: la búsqueda cancelada no debe emitir

        // Then - el estado final es el de populares
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(MainUiState.Success::class.java)
        assertThat((state as MainUiState.Success).movies).hasSize(5)
    }

    @Test
    fun whenNewSearchStartsWhileAnotherIsInFlight_onlyLatestResultIsShown() = runTest {
        // Given - "ba" responde tarde, "bat" responde enseguida
        fakeSearchRepository.respondTo("ba", flow {
            delay(1_000)
            emit(ResourceFactory.successMovies(MovieFactory.createMovieList(2)))
        })
        fakeSearchRepository.respondTo(
            "bat",
            flowOf(ResourceFactory.successMovies(MovieFactory.createMovieList(3)))
        )

        // When
        viewModel.searchMovies("ba")
        advanceTimeBy(100)
        viewModel.searchMovies("bat")
        advanceUntilIdle()

        // Then - la respuesta tardía de "ba" no pisa a la de "bat"
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(MainUiState.Success::class.java)
        assertThat((state as MainUiState.Success).movies).hasSize(3)
    }

    // retry - REPITE LA ÚLTIMA CARGA

    @Test
    fun whenRetryAfterPopularError_reloadsPopularMovies() = runTest {
        // Given - populares falla
        fakePopularMoviesRepository.shouldReturnError = true
        viewModel.getPopularMovies()
        advanceUntilIdle()

        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))

            // When - vuelve la conexión y el usuario reintenta
            val movies = MovieFactory.createMovieList(5)
            fakePopularMoviesRepository.shouldReturnError = false
            fakePopularMoviesRepository.movies = movies
            viewModel.retry()
            advanceUntilIdle()

            // Then
            assertThat(awaitItem()).isEqualTo(MainUiState.Loading)
            assertThat(awaitItem()).isEqualTo(MainUiState.Success(movies))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(2)
        assertThat(fakeSearchRepository.requested).isEmpty()
    }

    @Test
    fun whenRetryAfterSearchError_repeatsTheSameQuery() = runTest {
        // Given - populares cargó bien y después falla la búsqueda
        viewModel.getPopularMovies()
        advanceUntilIdle()
        fakeSearchRepository.respondTo("batman", flowOf(ResourceFactory.networkError()))
        viewModel.searchMovies("batman")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))

        // When
        val movies = MovieFactory.createMovieList(2)
        fakeSearchRepository.respondTo("batman", flowOf(ResourceFactory.successMovies(movies)))
        viewModel.retry()
        advanceUntilIdle()

        // Then - se repite la búsqueda, no populares
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Success(movies))
        assertThat(fakeSearchRepository.requested).containsExactly("batman", "batman")
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(1)
    }

    @Test
    fun whenPopularFailsAfterASearch_retryReloadsPopular() = runTest {
        // Given - una búsqueda correcta y, al borrar el texto, falla populares
        fakeSearchRepository.respondTo(
            "batman",
            flowOf(ResourceFactory.successMovies(MovieFactory.createMovieList(2)))
        )
        viewModel.searchMovies("batman")
        advanceUntilIdle()
        fakePopularMoviesRepository.shouldReturnError = true
        viewModel.getPopularMovies()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))

        // When
        val movies = MovieFactory.createMovieList(5)
        fakePopularMoviesRepository.shouldReturnError = false
        fakePopularMoviesRepository.movies = movies
        viewModel.retry()
        advanceUntilIdle()

        // Then - se repite populares, no la búsqueda anterior
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Success(movies))
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(2)
        assertThat(fakeSearchRepository.requested).containsExactly("batman")
    }

    // Se comprueba el estado y no el número de llamadas: con dos retry() seguidos, loadJob cancela
    // la primera carga antes de que arranque, así que el conteo pasaría aunque faltara el Loading.
    @Test
    fun whenRetryIsCalled_showsLoadingBeforeTheLoadStarts() = runTest {
        // Given
        fakePopularMoviesRepository.shouldReturnError = true
        viewModel.getPopularMovies()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))

        // When - sin advanceUntilIdle(): la carga todavía no ha corrido
        viewModel.retry()

        // Then
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Loading)
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(1)
    }

    @Test
    fun whenRetryFailsAgain_returnsToErrorAndCanRetryTheSameSearch() = runTest {
        // Given - la búsqueda falla y seguirá fallando
        fakeSearchRepository.respondTo(
            "batman",
            flowOf(ResourceFactory.loading(), ResourceFactory.networkError())
        )
        viewModel.searchMovies("batman")
        advanceUntilIdle()

        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))

            // When - primer reintento, sigue sin conexión
            viewModel.retry()
            advanceUntilIdle()

            // Then - se ve el Loading del reintento, y vuelve el Error
            assertThat(awaitItem()).isEqualTo(MainUiState.Loading)
            assertThat(awaitItem()).isEqualTo(MainUiState.Error(Constants.ERROR_NETWORK))
            cancelAndIgnoreRemainingEvents()
        }

        // When - segundo reintento
        viewModel.retry()
        advanceUntilIdle()

        // Then - sigue repitiendo la misma búsqueda
        assertThat(fakeSearchRepository.requested).containsExactly("batman", "batman", "batman")
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(0)
    }

    @Test
    fun whenRetryIsCalledWithoutError_doesNothing() = runTest {
        // Given - populares cargó correctamente
        val movies = MovieFactory.createMovieList(5)
        fakePopularMoviesRepository.movies = movies
        viewModel.getPopularMovies()
        advanceUntilIdle()

        // When
        viewModel.retry()
        advanceUntilIdle()

        // Then - ni recarga ni parpadeo de estado
        assertThat(fakePopularMoviesRepository.getPopularMoviesCallCount).isEqualTo(1)
        assertThat(viewModel.uiState.value).isEqualTo(MainUiState.Success(movies))
    }
}