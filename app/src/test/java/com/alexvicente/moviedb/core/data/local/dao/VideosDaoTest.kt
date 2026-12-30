package com.alexvicente.moviedb.core.data.local.dao

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alexvicente.moviedb.core.data.local.AppDatabase
import com.alexvicente.moviedb.core.data.local.entity.VideoEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * VideosDao con Room real en memoria + Robolectric.
 *
 * La consulta no lleva ORDER BY: SQLite no garantiza el orden, así que ningún test lo comprueba.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideosDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: VideosDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.videosDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // Cada campo con un valor distinto, para detectar columnas perdidas o intercambiadas
    private fun createEntity(
        id: String,
        movieId: Int = 550,
        name: String = "Tráiler oficial"
    ) = VideoEntity(
        id = id,
        movieId = movieId,
        name = name,
        key = "YoHD9XEInc0",
        site = "YouTube",
        type = "Trailer",
        official = true,
        publishedAt = "2025-02-14T16:00:07.000Z",
        size = 1080,
        iso6391 = "es",
        iso31661 = "MX",
        cachedAt = 1_700_000_000_123L
    )

    @Test
    fun whenVideosAreInserted_everyFieldIsReadBack() = runTest {
        // Given - uno oficial y otro no: así se prueban los dos valores del booleano
        val official = createEntity(id = "a")
        val unofficial = createEntity(id = "b").copy(official = false)

        // When
        dao.insertVideos(listOf(official, unofficial))

        // Then
        assertThat(dao.getVideosByMovieId(550)).containsExactly(official, unofficial)
    }

    @Test
    fun whenSeveralMoviesHaveVideos_eachMovieReadsOnlyItsOwn() = runTest {
        // Given
        dao.insertVideos(
            listOf(
                createEntity(id = "a", movieId = 550),
                createEntity(id = "b", movieId = 27205),
                createEntity(id = "c", movieId = 550)
            )
        )

        // When / Then - una película sin videos devuelve una lista vacía, y el repositorio pide la red
        assertThat(dao.getVideosByMovieId(550).map { it.id }).containsExactly("a", "c")
        assertThat(dao.getVideosByMovieId(27205).map { it.id }).containsExactly("b")
        assertThat(dao.getVideosByMovieId(999)).isEmpty()
    }

    @Test
    fun whenTheSameVideoIsInsertedAgain_theNewRowReplacesTheOldOne() = runTest {
        // Given
        dao.insertVideos(listOf(createEntity(id = "a", name = "Nombre viejo")))

        // When
        dao.insertVideos(listOf(createEntity(id = "a", name = "Nombre nuevo")))

        // Then
        assertThat(dao.getVideosByMovieId(550).map { it.name }).containsExactly("Nombre nuevo")
    }
}