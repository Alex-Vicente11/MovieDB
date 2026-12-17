package com.alexvicente.moviedb.features.genres.data.repository

import androidx.paging.testing.asSnapshot
import com.alexvicente.moviedb.features.genres.data.remote.api.MoviesByGenreApi
import com.alexvicente.moviedb.testutil.factories.MovieFactory
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * La API es un mockk estricto: si el repositorio le pasa otro genero, otra pagina o otro idioma,
 * el stub no coincide y el test falla.
 *
 * Queda fuera de este archivo: la logica de paginacion y los errores de carga (los cubre
 * MoviesByGenrePagingSourceTest) y los valores validos de PagingConfig: con prefetchDistance = 6,
 * pageSize = 1 o enablePlaceholders = true estos tests siguen en verde. Solo la combinacion
 * invalida prefetchDistance = 0 sin placeholders falla, porque la rechaza el propio Paging.
 */
class MoviesByGenreRepositoryImplTest {

    private lateinit var api: MoviesByGenreApi
    private lateinit var repository: MoviesByGenreRepositoryImpl

    @Before
    fun setUp() {
        api = mockk()
        repository = MoviesByGenreRepositoryImpl(api)
    }

    @Test
    fun whenAGenreIsRequested_emitsItsFirstPageMappedToDomain() = runTest {
        // Given - genero 35, pagina 1 e idioma exactos en el stub
        coEvery { api.getMoviesByGenre(35, 1, "es-MX") } returns
                MovieFactory.createMovieResponseDto(size = 3)

        // When
        val movies = repository.getMoviesByGenre(genreId = 35, language = "es-MX").asSnapshot { }

        // Then
        assertThat(movies.map { it.id }).containsExactly(1, 2, 3).inOrder()
        assertThat(movies.map { it.title }).containsExactly("Movie 1", "Movie 2", "Movie 3").inOrder()
    }

    @Test
    fun whenALanguageIsGiven_asksTheApiInThatLanguage() = runTest {
        // Given
        coEvery { api.getMoviesByGenre(28, 1, "en-US") } returns
                MovieFactory.createMovieResponseDto(size = 2)

        // When
        val movies = repository.getMoviesByGenre(genreId = 28, language = "en-US").asSnapshot { }

        // Then
        assertThat(movies.map { it.id }).containsExactly(1, 2).inOrder()
    }

    @Test
    fun whenLanguageIsOmitted_asksTheApiInSpanishMexico() = runTest {
        // Given
        coEvery { api.getMoviesByGenre(28, 1, "es-MX") } returns
                MovieFactory.createMovieResponseDto(size = 2)

        // When - sin language: aplica el valor por defecto de la interfaz
        val movies = repository.getMoviesByGenre(28).asSnapshot { }

        // Then
        assertThat(movies.map { it.id }).containsExactly(1, 2).inOrder()
    }
}