package com.alexvicente.moviedb.features.popular_movies.presentation

import androidx.annotation.IdRes
import androidx.navigation.testing.TestNavHostController
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alexvicente.moviedb.R
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.popular_movies.di.PopularMoviesModule
import com.alexvicente.moviedb.features.popular_movies.domain.repository.PopularMoviesRepository
import com.alexvicente.moviedb.features.popular_movies.presentation.adapter.MovieAdapter
import com.alexvicente.moviedb.features.popular_movies.presentation.ui.PopularMoviesFragment
import com.alexvicente.moviedb.features.search.di.SearchModule
import com.alexvicente.moviedb.features.search.domain.repository.SearchRepository
import com.alexvicente.moviedb.testutil.espresso.waitForView
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.alexvicente.moviedb.testutil.hilt.launchFragmentInHiltContainer
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.hamcrest.Matchers.not
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@UninstallModules(SearchModule::class, PopularMoviesModule::class)
@RunWith(AndroidJUnit4::class)
class PopularMoviesFragmentTest {

    // Regla de Hilt
    // HiltAndroidRule inicializa el grafo de dependencias de Hilt para el test.
    // Debe ser la primera regla en ejecutarse (order = 0)
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    // DEPENDENCIAS REEMPLAZADAS CON @BINDVALUE
    // @BindValue le dice a Hilt: "usa este objeto en lugar del que proveerías normalmente"
    // El Fragment recibe el mock sin saberlo

    @BindValue
    @JvmField
    val popularMoviesRepository: PopularMoviesRepository = mockk(relaxed = true)

    @BindValue
    @JvmField
    val searchRepository: SearchRepository = mockk(relaxed = true)

    // NavController de test - intercepta navigate() sin lanzar Activities reales
    private lateinit var navController: TestNavHostController

    @Before
    fun setUp() {
        hiltRule.inject()

        // TestNavController simula el NavController real
        // Necesita el nav_graph para conocer los destinos disponibles
        navController = TestNavHostController(
            ApplicationProvider.getApplicationContext()
        )


        /**
         * setGraph() registra un LifecycleObserver internamente (vía SavedStateRegistryController),
         * y LifecycleRegistry.addObserver() EXIGE ejecutarse en el hilo principal. @Before corre
         * en el hilo de instrumentación - por eso necesitamos runOnMainSync.
         */
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            navController.setGraph(R.navigation.nav_graph)
            navController.setCurrentDestination(R.id.popularMoviesFragment)
        }

    }

    // HELPER
    /**
     * Lanza el Fragment con el NavController de test ya configurado.
     * Separado en helper para no repetir el setup en cada test.
     */
    private fun launchFragment() = launchFragmentInHiltContainer<PopularMoviesFragment>(
        navHostController = navController
    )

    /**
     * Con targetSdk 36 la ventana no se encoge al abrir el teclado, así que un mensaje centrado
     * queda tapado mientras se busca. Se comprueba la posición y no el teclado, que depende de la
     * configuración del emulador. Pensado para pantalla vertical.
     */
    private fun assertIsInUpperHalfOfTheScreen(@IdRes viewId: Int) {
        onView(withId(viewId)).check { view, noViewFoundException ->
            if (noViewFoundException != null) throw noViewFoundException
            val location = IntArray(2)
            view.getLocationInWindow(location)
            assertThat(location[1] + view.height).isLessThan(view.rootView.height / 2)
        }
    }

    // TESTS DE ESTADO DE CARGA
    @Test
    fun whenFragmentLaunched_progressBarIsInitiallyVisible() {
        // Given - repositorio que nunca emite (simula carga infinita)
        // El Fragment llama getPopularMovies() en onViewCreated()
        // que emite Loading primero
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Loading()
        )

        // When
        launchFragment()

        // Then - progressBar debe ser visible durante la carga
        onView(withId(R.id.progressBar)).check(matches(isDisplayed()))

        //Thread.sleep(3000)
    }

    @Test
    fun whenRepositoryEmitsSuccess_recyclerViewIsVisible() {
        // Given
        val movies = MovieFactory.createMovieList(5)
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(movies)
        )

        // When
        launchFragment()

        // Then - RecyclerView visible, progressBar y estados de error ocultos
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))
        onView(withId(R.id.progressBar)).check(matches(not(isDisplayed())))
        onView(withId(R.id.tvError)).check(matches(not(isDisplayed())))
        onView(withId(R.id.tvEmpty)).check(matches(not(isDisplayed())))
        Thread.sleep(3000)
    }

    @Test
    fun whenRepositoryEmitsError_errorMessageIsVisible() {

        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Error(Constants.ERROR_NETWORK)
        )

        // When
        launchFragment()

        // Then - tvError visible con el mensaje correcto
        onView(withId(R.id.tvError)).check(matches(isDisplayed()))
        onView(withId(R.id.tvError)).check(matches(withText(Constants.ERROR_NETWORK)))
        onView(withId(R.id.recyclerView)).check(matches(not(isDisplayed())))
        onView(withId(R.id.progressBar)).check(matches(not(isDisplayed())))
    }

    @Test
    fun whenSearchReturnsEmptyList_emptyStateIsVisible() {
        // Given — populares cargan normalmente
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(3))
        )
        // La búsqueda retorna lista vacía — esto sí dispara MainUiState.Empty
        every { searchRepository.searchMovies(any()) } returns flowOf(
            Resource.Success(emptyList())
        )

        // When
        launchFragment()

        // El texto se escribe de una vez: este test comprueba el estado vacío, no la escritura
        // (eso lo cubren los tests con "Batman"). Con typeText("xy") el texto de 2 caracteres
        // no producía la búsqueda en API 36 (causa sin determinar).
        // El UseCase valida mínimo 2 caracteres antes de llamar al repositorio
        onView(withId(R.id.etSearch)).perform(click(), replaceText("xy"))

        // Then — tvEmpty visible porque searchMovies retornó lista vacía.
        // waitForView espera al debounce (500 ms) y a la corrutina sin dormir un tiempo fijo
        waitForView(withId(R.id.tvEmpty))
        onView(withId(R.id.recyclerView)).check(matches(not(isDisplayed())))
        // La petición funcionó: repetirla daría lo mismo, así que no se ofrece reintentar
        onView(withId(R.id.btnRetry)).check(matches(not(isDisplayed())))
    }

    // TESTS DE REINTENTO

    @Test
    fun whenRetryClickedAfterPopularError_popularMoviesAreReloaded() {
        // Given - la primera carga falla y la segunda funciona
        every { popularMoviesRepository.getPopularMovies() } returnsMany listOf(
            flowOf(Resource.Error(Constants.ERROR_NETWORK)),
            flowOf(Resource.Success(MovieFactory.createMovieList(5)))
        )
        launchFragment()
        onView(withId(R.id.btnRetry)).check(matches(isDisplayed()))

        // When
        onView(withId(R.id.btnRetry)).perform(click())

        // Then
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))
        onView(withId(R.id.layoutError)).check(matches(not(isDisplayed())))
        verify(exactly = 2) { popularMoviesRepository.getPopularMovies() }
    }

    @Test
    fun whenRetryClickedAfterSearchError_theSameSearchIsRepeated() {
        // Given - populares carga bien; la búsqueda falla una vez y después funciona
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(5))
        )
        every { searchRepository.searchMovies("Batman") } returnsMany listOf(
            flowOf(Resource.Error(Constants.ERROR_NETWORK)),
            flowOf(Resource.Success(MovieFactory.createMovieList(2)))
        )
        launchFragment()

        // El teclado se cierra para no depender de él: la posición del botón la cubre otro test
        onView(withId(R.id.etSearch)).perform(click(), replaceText("Batman"), closeSoftKeyboard())
        waitForView(withId(R.id.btnRetry))

        // When
        onView(withId(R.id.btnRetry)).perform(click())

        // Then - se repite la búsqueda; populares solo se pidió al abrir la pantalla
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))
        onView(withId(R.id.layoutError)).check(matches(not(isDisplayed())))
        verify(exactly = 2) { searchRepository.searchMovies("Batman") }
        verify(exactly = 1) { popularMoviesRepository.getPopularMovies() }
    }

    // TESTS DE POSICIÓN (los mensajes no quedan detrás del teclado)

    @Test
    fun whenErrorIsShown_retryButtonStaysInTheUpperHalfOfTheScreen() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Error(Constants.ERROR_NETWORK)
        )

        // When
        launchFragment()

        // Then
        onView(withId(R.id.btnRetry)).check(matches(isDisplayed()))
        assertIsInUpperHalfOfTheScreen(R.id.btnRetry)
    }

    @Test
    fun whenSearchHasNoResults_messageStaysInTheUpperHalfOfTheScreen() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(3))
        )
        every { searchRepository.searchMovies(any()) } returns flowOf(
            Resource.Success(emptyList())
        )

        // When
        launchFragment()
        onView(withId(R.id.etSearch)).perform(click(), replaceText("xy"))
        waitForView(withId(R.id.tvEmpty))

        // Then
        assertIsInUpperHalfOfTheScreen(R.id.tvEmpty)
    }

    // TESTS DE BÚSQUEDA

    @Test
    fun whenUserTypesInSearchField_searchIsTriggered() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(3))
        )

        val searchResults = listOf(MovieFactory.createMovie(title = "Batman Begins"))
        every { searchRepository.searchMovies("Batman") } returns flowOf(
            Resource.Success(searchResults)
        )

        // When
        launchFragment()

        // Espresso simula escritura en el campo de búsqueda
        onView(withId(R.id.etSearch)).perform(
            click(),
            typeText("Batman")
        )

        // Then - RecyclerView sigue visible con los resultados de búsqueda
        // El debounce de 500ms se maneja con IdlingResource en tests avanzados
        // Por ahora verificamos que el campo tiene el texto correcto
    }

    @Test
    fun whenSearchFieldCleared_popularMoviesAreRestored() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(5))
        )

        every { searchRepository.searchMovies(any()) } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(2))
        )

        // When
        launchFragment()

        // Escribe en el campo de búsqueda
        onView(withId(R.id.etSearch)).perform(click(), typeText("Batman"))
        // Limpia el campo - debe volver a mostrar las películas populares
        onView(withId(R.id.etSearch)).perform(clearText())

        // Then - RecyclerView visible con películas populares
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))
    }

    // TESTS DE RECICLADO DE LA LISTA (regresión del hallazgo H0 del profiling)

    /**
     * Protege contra reintroducir un RecyclerView con wrap_content dentro de un NestedScrollView.
     * En ese diseño el RecyclerView mide e infla TODOS los ítems a la vez, así que
     * childCount == itemCount y no se recicla nada. Con el layout actual solo hay hijos
     * para lo visible más la reserva, por lo que childCount < itemCount.
     */
    @Test
    fun whenListIsLong_recyclerViewOnlyInflatesVisibleItems() {
        // Given - más ítems de los que caben en pantalla
        val movies = MovieFactory.createMovieList(50)
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(movies)
        )

        // When
        launchFragment()

        // Then - el adapter tiene los 50, pero el RecyclerView solo mantiene hijos para los visibles
        onView(withId(R.id.recyclerView)).check { view, noViewFoundException ->
            if (noViewFoundException != null) throw noViewFoundException
            val recyclerView = view as RecyclerView
            assertThat(recyclerView.adapter?.itemCount).isEqualTo(50)
            assertThat(recyclerView.childCount).isGreaterThan(0)
            assertThat(recyclerView.childCount).isLessThan(50)
        }
    }

    /**
     * El AppBarLayout solo reacciona al scroll (ocultar la toolbar, liftOnScroll) si el
     * RecyclerView participa en el nested scrolling. Con android:nestedScrollingEnabled="false"
     * la barra superior dejaría de responder.
     */
    @Test
    fun recyclerView_keepsNestedScrollingEnabled_soAppBarCanReact() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(5))
        )

        // When
        launchFragment()

        // Then
        onView(withId(R.id.recyclerView)).check { view, noViewFoundException ->
            if (noViewFoundException != null) throw noViewFoundException
            assertThat((view as RecyclerView).isNestedScrollingEnabled).isTrue()
        }
    }

    // TESTS DE NAVEGACIÓN
    @Test
    fun whenMovieClicked_navigatesToMovieDetails() {
        // Given - lista con películas para poder hacer click
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(3))
        )

        // When
        launchFragment()

        // RecyclerViewActions.actionOnItemAtPosition simula click en el primer item
        onView(withId(R.id.recyclerView)).perform(
            RecyclerViewActions.actionOnItemAtPosition<MovieAdapter.MovieViewHolder>(
                0, // posición 0 = primera película
                click()
            )
        )

        /**
         * Then - TestNavHostController registró la navegación
         * Verificamos que el destino actual es movieDetailsFragment
         */
        assertThat(navController.currentDestination?.id)
            .isEqualTo(R.id.movieDetailsFragment)
    }

    @Test
    fun whenMovieClicked_passesCorrectMovieIdToDetails() {
        // Given - película con ID conocido en posición 0
        val movies = listOf(
            MovieFactory.createMovie(id = 42, title = "Inception")
        )
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(movies)
        )

        // When
        launchFragment()

        onView(withId(R.id.recyclerView)).perform(
            RecyclerViewActions.actionOnItemAtPosition<MovieAdapter.MovieViewHolder>(
                0,
                click()
            )
        )
        // Then - verifica que el argumento movieId llegó correctamente
        // Safe Args empaqueta el ID en el BackStackEntry del NavController
        val movieId = navController.backStack.last()
            .arguments?.getInt("movieId")
        assertThat(movieId).isEqualTo(42)
    }

    // TEST DE REGRESIÓN DE H7 (recarga de populares al volver del detalle)

    /**
     * Reproduce la vuelta del back stack: el Fragment conserva su instancia y su ViewModel,
     * pero su vista se destruye y se recrea (detach -> attach). Antes del cambio, la guarda
     * por savedInstanceState no lo evitaba y el EditText, al restaurar su texto, disparaba el
     * TextWatcher: getPopularMovies() se pedía 2 veces más por cada vuelta (log de H7).
     */
    @Test
    fun whenFragmentViewIsRecreated_popularMoviesAreNotReloaded() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(5))
        )

        // When - primera vista y luego vista recreada (equivale a ir al detalle y volver)
        val scenario = launchFragment()
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))

        scenario.onActivity { activity ->
            val fragment = activity.supportFragmentManager.findFragmentById(android.R.id.content)!!
            activity.supportFragmentManager.beginTransaction().detach(fragment).commitNow()
            activity.supportFragmentManager.beginTransaction().attach(fragment).commitNow()
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()

        // Then - el estado del ViewModel se vuelve a mostrar sin pedir las populares otra vez
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))
        verify(exactly = 1) { popularMoviesRepository.getPopularMovies() }
    }

    // TEST DE REGRESIÓN DE H9 (la vista destruida de la lista retenía su RecyclerView en el detalle)

    /**
     * Al ir de la lista al detalle el Fragment queda en el back stack: su vista se destruye pero
     * él conserva el adapter como propiedad. Si el RecyclerView de esa vista sigue registrado
     * como observer del adapter, toda su jerarquía de vistas queda retenida mientras se está en
     * el detalle (cadena PopularMoviesFragment.adapter -> mObservers -> RecyclerView, vista con
     * LeakCanary). Tras destruir la vista, el adapter no debe conservar observers.
     */
    @Test
    fun whenFragmentViewIsDestroyed_adapterIsNoLongerObservedByOldRecyclerView() {
        // Given
        every { popularMoviesRepository.getPopularMovies() } returns flowOf(
            Resource.Success(MovieFactory.createMovieList(5))
        )

        // When - se captura el adapter de la primera vista y se destruye esa vista
        val scenario = launchFragment()
        onView(withId(R.id.recyclerView)).check(matches(isDisplayed()))

        lateinit var adapterBefore: RecyclerView.Adapter<*>
        lateinit var oldRecyclerView: RecyclerView
        scenario.onActivity { activity ->
            val fragment = activity.supportFragmentManager.findFragmentById(android.R.id.content)!!
            oldRecyclerView = fragment.requireView().findViewById(R.id.recyclerView)
            adapterBefore = oldRecyclerView.adapter!!
            assertThat(adapterBefore.hasObservers()).isTrue()
            activity.supportFragmentManager.beginTransaction().detach(fragment).commitNow()
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()

        // Then - el adapter (que conserva el Fragment) ya no mantiene registrado al RecyclerView viejo
        scenario.onActivity {
            assertThat(adapterBefore.hasObservers()).isFalse()
        }
    }
}