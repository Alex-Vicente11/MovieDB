package com.alexvicente.moviedb.features.favorites.presentation

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.favorites.domain.usecase.AddFavoriteUseCase
import com.alexvicente.moviedb.features.favorites.domain.usecase.GetFavoritesUseCase
import com.alexvicente.moviedb.features.favorites.domain.usecase.IsFavoriteUseCase
import com.alexvicente.moviedb.features.favorites.domain.usecase.RemoveFavoriteUseCase
import com.alexvicente.moviedb.testutil.factories.FavoriteFactory
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.alexvicente.moviedb.testutil.fakes.FakeFavoritesRepository
import com.alexvicente.moviedb.testutil.rules.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * FakeFavoritesRepository se comporta como Room: la lista vive en un StateFlow que no
 * termina, y `isFavoriteRepo(id)` se deriva de esa lista. Por eso add/remove cambian el
 * estado que ve el ViewModel sin configurar flows a mano en cada test.
 *
 * Con StandardTestDispatcher, lo que lanza el ViewModel (incluido el `init`) no se
 * ejecuta hasta advanceUntilIdle().
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var fakeRepository: FakeFavoritesRepository
    private lateinit var viewModel: FavoritesViewModel

    @Before
    fun setUp() {
        fakeRepository = FakeFavoritesRepository()
    }

    // El ViewModel carga favoritos en el init: los tests configuran el fake ANTES de llamar a esto
    private fun createViewModel() {
        viewModel = FavoritesViewModel(
            GetFavoritesUseCase(fakeRepository),
            AddFavoriteUseCase(fakeRepository),
            RemoveFavoriteUseCase(fakeRepository),
            IsFavoriteUseCase(fakeRepository)
        )
    }

    // ── Tests de uiState ─────────────────────────────────────────────────────

    @Test
    fun whenCreated_initialStateIsLoading() = runTest {
        // When - sin advanceUntilIdle(): la colección del init todavía no se ejecutó
        createViewModel()

        // Then
        assertThat(viewModel.uiState.value).isInstanceOf(FavoritesUiState.Loading::class.java)
    }

    @Test
    fun whenFavoritesListIsEmpty_emitsEmptyState() = runTest {
        createViewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value).isInstanceOf(FavoritesUiState.Empty::class.java)
    }

    @Test
    fun whenFavoritesExist_emitsSuccessWithData() = runTest {
        // Given
        fakeRepository.setFavorites(
            listOf(
                FavoriteFactory.createFavorite(id = 1, title = "Inception", voteAverage = 8.8),
                FavoriteFactory.createFavorite(id = 2, title = "Interstellar")
            )
        )

        // When
        createViewModel()
        advanceUntilIdle()

        // Then
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(FavoritesUiState.Success::class.java)
        assertThat((state as FavoritesUiState.Success).favorites).hasSize(2)
        assertThat(state.favorites.map { it.title })
            .containsExactly("Inception", "Interstellar").inOrder()
        assertThat(state.favorites.first().voteAverage).isEqualTo(8.8)
        assertThat(state.favorites.first().id).isEqualTo(1)
    }

    @Test
    fun whenRoomEmitsUpdate_uiStateUpdatesReactively() = runTest {
        // Given - sin favoritos
        createViewModel()

        // When / Then - se colecta desde el principio para ver TODAS las transiciones
        // (la versión anterior hacía advanceUntilIdle() antes y solo veía el estado final)
        viewModel.uiState.test {
            assertThat(awaitItem()).isInstanceOf(FavoritesUiState.Loading::class.java)

            advanceUntilIdle()
            assertThat(awaitItem()).isInstanceOf(FavoritesUiState.Empty::class.java)

            // Room emite: aparece un favorito
            fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 1)))
            advanceUntilIdle()

            val success = awaitItem()
            assertThat(success).isInstanceOf(FavoritesUiState.Success::class.java)
            assertThat((success as FavoritesUiState.Success).favorites).hasSize(1)
            assertThat(success.favorites.first().title).isEqualTo("Inception")

            cancelAndIgnoreRemainingEvents()
        }
    }

    // ── Tests de removeFavorite ───────────────────────────────────────────────

    @Test
    fun whenRemoveFavoriteCalled_delegatesToRepository() = runTest {
        createViewModel()
        advanceUntilIdle()

        viewModel.removeFavorite(movieId = 42)
        advanceUntilIdle()

        assertThat(fakeRepository.removedIds).containsExactly(42)
    }

    @Test
    fun whenRemoveFavoriteCalledMultipleTimes_eachCallDelegates() = runTest {
        createViewModel()
        advanceUntilIdle()

        viewModel.removeFavorite(1)
        viewModel.removeFavorite(2)
        viewModel.removeFavorite(3)
        advanceUntilIdle()

        assertThat(fakeRepository.removedIds).containsExactly(1, 2, 3).inOrder()
    }

    // ── Tests de isFavoriteState ──────────────────────────────────────────────

    @Test
    fun whenObserveIsFavoriteCalled_updatesIsFavoriteState() = runTest {
        // Given - la película 99 ya es favorita
        val movie = MovieFactory.createMovie(id = 99)
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 99)))
        createViewModel()

        // When
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        // Then
        assertThat(viewModel.isFavoriteState.value).isTrue()
    }

    @Test
    fun whenMovieIsNotFavorite_isFavoriteStateIsFalse() = runTest {
        val movie = MovieFactory.createMovie(id = 99)
        createViewModel()

        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    @Test
    fun whenFavoriteIsRemovedExternally_isFavoriteStateBecomesFalse() = runTest {
        // Given - favorita y observada
        val movie = MovieFactory.createMovie(id = 99)
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 99)))
        createViewModel()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isTrue()

        // When - la fila desaparece de Room (por ejemplo, desde la pantalla de favoritos)
        fakeRepository.setFavorites(emptyList())
        advanceUntilIdle()

        // Then - el estado sigue la base de datos, no solo la primera emisión
        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    // ── Tests de toggleFavorite ───────────────────────────────────────────────

    @Test
    fun whenToggleFavoriteAndIsNotFavorite_addsFavorite() = runTest {
        val movie = MovieFactory.createMovie(id = 99)
        createViewModel()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        viewModel.toggleFavorite()
        advanceUntilIdle()

        assertThat(fakeRepository.addedMovies).containsExactly(movie)
        assertThat(fakeRepository.removedIds).isEmpty()
        // El fake actualiza la lista, y el ViewModel lo refleja
        assertThat(viewModel.isFavoriteState.value).isTrue()
    }

    @Test
    fun whenToggleFavoriteAndIsFavorite_removesFavorite() = runTest {
        val movie = MovieFactory.createMovie(id = 99)
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 99)))
        createViewModel()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        viewModel.toggleFavorite()
        advanceUntilIdle()

        assertThat(fakeRepository.removedIds).containsExactly(99)
        assertThat(fakeRepository.addedMovies).isEmpty()
        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    @Test
    fun whenToggleFavoriteWithoutObserving_doesNothing() = runTest {
        createViewModel()
        advanceUntilIdle()

        viewModel.toggleFavorite()
        advanceUntilIdle()

        assertThat(fakeRepository.addedMovies).isEmpty()
        assertThat(fakeRepository.removedIds).isEmpty()
    }

    @Test
    fun whenToggleFavoriteTwice_returnsToOriginalState() = runTest {
        val movie = MovieFactory.createMovie(id = 99)
        createViewModel()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isFalse()

        // Primer toggle: agrega
        viewModel.toggleFavorite()
        advanceUntilIdle()
        assertThat(fakeRepository.addedMovies).containsExactly(movie)
        assertThat(viewModel.isFavoriteState.value).isTrue()

        // Segundo toggle: quita, sin nuevas altas
        viewModel.toggleFavorite()
        advanceUntilIdle()
        assertThat(fakeRepository.removedIds).containsExactly(99)
        assertThat(fakeRepository.addedMovies).containsExactly(movie)
        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    @Test
    fun whenObserveIsFavoriteCalledTwice_isFavoriteStateReflectsLastMovie() = runTest {
        // Given - solo la película 1 es favorita
        val movie1 = MovieFactory.createMovie(id = 1)
        val movie2 = MovieFactory.createMovie(id = 2)
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 1)))
        createViewModel()

        viewModel.observeIsFavorite(movie1)
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isTrue()

        viewModel.observeIsFavorite(movie2)
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    /**
     * Los flows de Room no terminan: mientras la fila exista siguen emitiendo. Si cada llamada a
     * observeIsFavorite() deja vivo su collector (el Job anterior no se cancela), tras N llamadas
     * hay N collectors activos hasta que el ViewModel se limpia. El fake cuenta los collectors
     * vivos de isFavoriteRepo(), y su flow tampoco termina, igual que el de Room.
     */
    @Test
    fun whenObserveIsFavoriteCalledTwice_onlyTheLastCollectorStaysActive() = runTest {
        val movie = MovieFactory.createMovie(id = 99)
        createViewModel()

        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        assertThat(fakeRepository.activeIsFavoriteCollectors).isEqualTo(1)
    }

    // Caracterización: observeIsFavorite() no reinicia isFavoriteState al cambiar de película.
    // Hasta que el flow de la nueva película emite, el estado sigue siendo el de la anterior;
    // con Room (que emite de forma asíncrona) esa ventana es real y un toggleFavorite() dentro
    // de ella decidiría con el valor equivocado. Cuando se decida corregirlo (por ejemplo,
    // reiniciando a false al cambiar de película), este es el test que se actualiza.
    @Test
    fun whenObserveIsFavoriteForAnotherMovie_isFavoriteStateKeepsPreviousValueUntilFirstEmission() = runTest {
        // Given - la película 1 es favorita y está observada
        val movie1 = MovieFactory.createMovie(id = 1)
        val movie2 = MovieFactory.createMovie(id = 2)
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 1)))
        createViewModel()
        viewModel.observeIsFavorite(movie1)
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isTrue()

        // When - se pasa a la película 2, sin dejar que la nueva colección emita
        viewModel.observeIsFavorite(movie2)

        // Then - todavía es el valor de la película 1...
        assertThat(viewModel.isFavoriteState.value).isTrue()

        // ...y se corrige cuando llega la primera emisión de la película 2
        advanceUntilIdle()
        assertThat(viewModel.isFavoriteState.value).isFalse()
    }

    @Test
    fun whenRemoveFavoriteCalled_uiStateUpdatesToEmpty() = runTest {
        // Given - un favorito cargado
        fakeRepository.setFavorites(listOf(FavoriteFactory.createFavorite(id = 1)))
        createViewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isInstanceOf(FavoritesUiState.Success::class.java)

        // When - el fake actualiza la lista al borrar, como haría Room
        viewModel.removeFavorite(1)
        advanceUntilIdle()

        // Then
        assertThat(viewModel.uiState.value).isInstanceOf(FavoritesUiState.Empty::class.java)
    }

    // ── Tests de errorEvent ───────────────────────────────────────────────────

    @Test
    fun whenRemoveFavoriteFails_emitsErrorEvent() = runTest {
        // Given
        fakeRepository.removeResult = Resource.Error(Constants.ERROR_DATABASE)
        createViewModel()
        advanceUntilIdle()

        // When / Then - errorEvent no tiene replay: hay que colectar antes de provocar el error
        viewModel.errorEvent.test {
            viewModel.removeFavorite(1)
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo(Constants.ERROR_DATABASE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAddFavoriteFails_emitsErrorEvent() = runTest {
        // Given
        val movie = MovieFactory.createMovie(id = 99)
        fakeRepository.addResult = Resource.Error("No se pudo guardar el favorito.")
        createViewModel()
        viewModel.observeIsFavorite(movie)
        advanceUntilIdle()

        // When / Then
        viewModel.errorEvent.test {
            viewModel.toggleFavorite()
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo("No se pudo guardar el favorito.")
            cancelAndIgnoreRemainingEvents()
        }
    }
}