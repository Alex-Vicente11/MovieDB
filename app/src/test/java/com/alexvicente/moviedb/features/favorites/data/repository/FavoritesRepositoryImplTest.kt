package com.alexvicente.moviedb.features.favorites.data.repository

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.local.dao.FavoritesDao
import com.alexvicente.moviedb.core.data.local.entity.FavoriteEntity
import com.alexvicente.moviedb.core.data.util.AppError
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.testutil.factories.FavoriteFactory
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * El DAO es un mockk estricto (sin relaxed): una llamada sin stub lanza MockKException,
 * asi que un test falla si el repositorio llama al metodo o al id equivocado.
 *
 * La reactividad de Room (que el Flow vuelva a emitir al cambiar la tabla) es del DAO, no del
 * repositorio: se prueba con Room real en FavoritesRepositoryPersistenceTest.
 */
class FavoritesRepositoryImplTest {

    private lateinit var dao: FavoritesDao
    private lateinit var repository: FavoritesRepositoryImpl

    @Before
    fun setUp() {
        dao = mockk()
        repository = FavoritesRepositoryImpl(dao)
    }

    private fun entity(movieId: Int, addedAt: Long = 0L) = FavoriteEntity(
        movieId = movieId,
        title = "Movie $movieId",
        posterPath = null,
        voteAverage = 7.0,
        releaseDate = "2000-01-01",
        overview = "Overview $movieId",
        addedAt = addedAt
    )

    // getAllFavoritesRepo

    @Test
    fun whenDaoEmitsAnEntity_mapsEveryFieldToDomain() = runTest {
        // Given - cada campo con un valor distinto para detectar campos intercambiados
        val entity = FavoriteEntity(
            movieId = 550,
            title = "Fight Club",
            posterPath = "/fc.jpg",
            voteAverage = 8.4,
            releaseDate = "1999-10-15",
            overview = "An insomniac office worker",
            addedAt = 1_700_000_000_123L
        )
        every { dao.getAllFavorites() } returns flowOf(listOf(entity))

        // When / Then
        repository.getAllFavoritesRepo().test {
            assertThat(awaitItem()).containsExactly(
                FavoriteFactory.createFavorite(
                    id = 550,
                    title = "Fight Club",
                    posterPath = "/fc.jpg",
                    voteAverage = 8.4,
                    releaseDate = "1999-10-15",
                    overview = "An insomniac office worker",
                    addedAt = 1_700_000_000_123L
                )
            )
            awaitComplete()
        }
    }

    @Test
    fun whenDaoEmitsSeveralEntities_keepsTheOrderTheDaoGaveThem() = runTest {
        // Given - ni por id ni por addedAt: el orden (added_at DESC) lo decide el DAO
        every { dao.getAllFavorites() } returns flowOf(
            listOf(
                entity(movieId = 30, addedAt = 200L),
                entity(movieId = 10, addedAt = 300L),
                entity(movieId = 20, addedAt = 100L)
            )
        )

        // When / Then
        repository.getAllFavoritesRepo().test {
            assertThat(awaitItem().map { it.id }).containsExactly(30, 10, 20).inOrder()
            awaitComplete()
        }
    }

    // isFavoriteRepo

    @Test
    fun whenDaoReportsFavorite_isFavoriteEmitsTrue() = runTest {
        // Given
        every { dao.isFavorite(7) } returns flowOf(true)

        // When / Then
        repository.isFavoriteRepo(7).test {
            assertThat(awaitItem()).isTrue()
            awaitComplete()
        }
    }

    @Test
    fun whenDaoReportsNotFavorite_isFavoriteEmitsFalse() = runTest {
        // Given
        every { dao.isFavorite(8) } returns flowOf(false)

        // When / Then
        repository.isFavoriteRepo(8).test {
            assertThat(awaitItem()).isFalse()
            awaitComplete()
        }
    }

    // addFavoriteRepo

    @Test
    fun whenAddSucceeds_savesTheMovieAsFavoriteEntityAndReturnsSuccess() = runTest {
        // Given
        val saved = slot<FavoriteEntity>()
        coEvery { dao.addFavorite(capture(saved)) } just Runs
        val movie = MovieFactory.createMovie(
            id = 550,
            title = "Fight Club",
            overview = "An insomniac office worker",
            posterPath = "/fc.jpg",
            voteAverage = 8.4,
            releaseDate = "1999-10-15"
        )

        // When
        val result = repository.addFavoriteRepo(movie)

        // Then
        assertThat(result).isEqualTo(Resource.Success(Unit))
        // addedAt es System.currentTimeMillis(): no es determinista, se compara el resto
        assertThat(saved.captured.copy(addedAt = 0L)).isEqualTo(
            FavoriteEntity(
                movieId = 550,
                title = "Fight Club",
                posterPath = "/fc.jpg",
                voteAverage = 8.4,
                releaseDate = "1999-10-15",
                overview = "An insomniac office worker",
                addedAt = 0L
            )
        )
        coVerify(exactly = 1) { dao.addFavorite(any()) }
        coVerify(exactly = 0) { dao.removeFavorite(any()) }
    }

    @Test
    fun whenAddFails_returnsErrorWithMappedAppError() = runTest {
        // Given
        coEvery { dao.addFavorite(any()) } throws IllegalStateException("disk full")

        // When
        val result = repository.addFavoriteRepo(MovieFactory.createMovie())

        // Then - IllegalStateException cae en la rama else de ErrorMapper
        assertThat(result).isEqualTo(
            Resource.Error<Unit>(
                message = Constants.ERROR_UNKNOWN,
                error = AppError.Unknown(Constants.ERROR_UNKNOWN)
            )
        )
        coVerify(exactly = 1) { dao.addFavorite(any()) }
    }

    // removeFavoriteRepo

    @Test
    fun whenRemoveSucceeds_deletesByMovieIdAndReturnsSuccess() = runTest {
        // Given
        coEvery { dao.removeFavorite(550) } just Runs

        // When
        val result = repository.removeFavoriteRepo(550)

        // Then
        assertThat(result).isEqualTo(Resource.Success(Unit))
        coVerify(exactly = 1) { dao.removeFavorite(550) }
        coVerify(exactly = 0) { dao.addFavorite(any()) }
    }

    @Test
    fun whenRemoveFails_returnsErrorWithMappedAppError() = runTest {
        // Given - un error distinto al de agregar, para probar el mapeo en cada catch
        coEvery { dao.removeFavorite(550) } throws IOException("io")

        // When
        val result = repository.removeFavoriteRepo(550)

        // Then
        assertThat(result).isEqualTo(
            Resource.Error<Unit>(
                message = Constants.ERROR_NETWORK,
                error = AppError.Network(Constants.ERROR_NETWORK)
            )
        )
        coVerify(exactly = 1) { dao.removeFavorite(550) }
    }

    // Cancelacion: debe propagarse, no convertirse en Resource.Error.
    // Si se quita el catch de CancellationException, el catch generico la atrapa y devuelve Error.

    @Test
    fun whenAddIsCancelled_cancellationIsRethrown() = runTest {
        // Given
        coEvery { dao.addFavorite(any()) } throws CancellationException("cancelled")

        // When
        val outcome = runCatching { repository.addFavoriteRepo(MovieFactory.createMovie()) }

        // Then
        assertThat(outcome.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun whenRemoveIsCancelled_cancellationIsRethrown() = runTest {
        // Given
        coEvery { dao.removeFavorite(550) } throws CancellationException("cancelled")

        // When
        val outcome = runCatching { repository.removeFavoriteRepo(550) }

        // Then
        assertThat(outcome.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
    }

    // Falla la lectura de Room
    // Caracterización: los Flow no llevan catch, así que la excepción llega al colector. Room es la única
    // fuente de Favoritos: no hay red a la que recurrir.

    @Test
    fun whenReadingTheFavoritesFails_theExceptionReachesTheCollector() = runTest {
        // Given
        every { dao.getAllFavorites() } returns
                flow<List<FavoriteEntity>> { throw IllegalStateException("base de datos ilegible") }

        // When / Then
        repository.getAllFavoritesRepo().test {
            assertThat(awaitError()).hasMessageThat().isEqualTo("base de datos ilegible")
        }
    }

    @Test
    fun whenReadingIsFavoriteFails_theExceptionReachesTheCollector() = runTest {
        // Given
        every { dao.isFavorite(7) } returns flow<Boolean> { throw IllegalStateException("base de datos ilegible") }

        // When / Then
        repository.isFavoriteRepo(7).test {
            assertThat(awaitError()).hasMessageThat().isEqualTo("base de datos ilegible")
        }
    }
}