package com.alexvicente.moviedb.features.favorites.data.repository

import android.app.Application
import app.cash.turbine.test
import com.alexvicente.moviedb.testutil.factories.FavoriteFactory
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.alexvicente.moviedb.testutil.rules.InMemoryDatabaseRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El repositorio con Room real. Solo prueba lo que un DAO simulado no puede demostrar: que agregar y
 * quitar se refleja en los Flow que ya se están observando, sin volver a suscribirse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FavoritesRepositoryPersistenceTest {

    @get:Rule
    val database = InMemoryDatabaseRule()

    private lateinit var repository: FavoritesRepositoryImpl

    private val movie = MovieFactory.createMovie(id = 550, title = "El club de la pelea")

    @Before
    fun setUp() {
        repository = FavoritesRepositoryImpl(database.db.favoritesDao())
    }

    @Test
    fun whenAMovieIsAddedAndRemoved_theObservedListChangesWithoutResubscribing() = runTest {
        // Given
        val expected = FavoriteFactory.createFavorite(
            id = movie.id,
            title = movie.title,
            posterPath = movie.posterPath,
            voteAverage = movie.voteAverage,
            releaseDate = movie.releaseDate,
            overview = movie.overview,
            addedAt = 0L
        )

        // When / Then
        repository.getAllFavoritesRepo().test {
            assertThat(awaitItem()).isEmpty()

            repository.addFavoriteRepo(movie)
            // addedAt es System.currentTimeMillis(): no es determinista, se compara el resto
            assertThat(awaitItem().map { it.copy(addedAt = 0L) }).containsExactly(expected)

            repository.removeFavoriteRepo(movie.id)
            assertThat(awaitItem()).isEmpty()

            cancelAndIgnoreRemainingEvents() // un Flow de Room no termina
        }
    }

    @Test
    fun whenAMovieIsAddedAndRemoved_theObservedIsFavoriteChangesWithoutResubscribing() = runTest {
        // When / Then
        repository.isFavoriteRepo(movie.id).test {
            assertThat(awaitItem()).isFalse()

            repository.addFavoriteRepo(movie)
            assertThat(awaitItem()).isTrue()

            repository.removeFavoriteRepo(movie.id)
            assertThat(awaitItem()).isFalse()

            cancelAndIgnoreRemainingEvents() // un Flow de Room no termina
        }
    }
}