package com.alexvicente.moviedb.core.data.local.dao

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alexvicente.moviedb.core.data.local.AppDatabase
import com.alexvicente.moviedb.core.data.local.entity.MovieDetailsEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * MovieDetailsDao con Room real en memoria + Robolectric.
 *
 * genres_json es solo un String para el DAO: la conversión a géneros la prueba el test del mapper.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MovieDetailsDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: MovieDetailsDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.movieDetailsDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // Cada campo con un valor distinto, para detectar columnas perdidas o intercambiadas
    private fun createEntity(
        id: Int = 27205,
        title: String = "El origen",
        cachedAt: Long = 1_700_000_000_123L
    ) = MovieDetailsEntity(
        id = id,
        title = title,
        overview = "Un ladrón de sueños",
        posterPath = "/poster.jpg",
        backdropPath = "/backdrop.jpg",
        voteAverage = 8.4,
        voteCount = 36000,
        releaseDate = "2010-07-15",
        popularity = 91.5,
        runtime = 148,
        budget = 160_000_000L,
        revenue = 839_030_630L,
        genresJson = """[{"id":878,"name":"Ciencia ficción"}]""",
        tagline = "Tu mente es la escena del crimen",
        cachedAt = cachedAt
    )

    @Test
    fun whenDetailsAreInserted_everyFieldIsReadBack() = runTest {
        // Given
        val entity = createEntity()

        // When
        dao.insertMovieDetails(entity)

        // Then
        assertThat(dao.getMovieDetails(entity.id)).isEqualTo(entity)
    }

    @Test
    fun whenOptionalFieldsAreNull_theyAreReadBackAsNull() = runTest {
        // Given
        val entity = createEntity().copy(
            posterPath = null,
            backdropPath = null,
            runtime = null,
            budget = null,
            revenue = null,
            tagline = null
        )

        // When
        dao.insertMovieDetails(entity)

        // Then
        assertThat(dao.getMovieDetails(entity.id)).isEqualTo(entity)
    }

    @Test
    fun whenTheMovieIsNotSaved_returnsNull() = runTest {
        // Given - otra película en la tabla: con la tabla vacía, el test pasaría aunque faltara el filtro
        dao.insertMovieDetails(createEntity(id = 550))

        // When / Then
        assertThat(dao.getMovieDetails(27205)).isNull()
    }

    @Test
    fun whenTheSameMovieIsInsertedAgain_theNewRowReplacesTheOldOne() = runTest {
        // Given
        dao.insertMovieDetails(createEntity(title = "Título viejo", cachedAt = 1_000L))

        // When
        dao.insertMovieDetails(createEntity(title = "Título nuevo", cachedAt = 2_000L))

        // Then - cachedAt también cambia: de él depende que la caché vuelva a ser válida
        val saved = dao.getMovieDetails(27205)
        assertThat(saved?.title).isEqualTo("Título nuevo")
        assertThat(saved?.cachedAt).isEqualTo(2_000L)
    }
}