package com.alexvicente.moviedb.testutil.fakes

import androidx.paging.PagingData
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.genres.domain.repository.MoviesByGenreRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * `PagingData.from(lista)` basta en tests de
 * ViewModel (los sourceLoadStates solo importan en pantallas Compose).
 *
 * Un género sin entrada en `moviesByGenre` devuelve una lista vacía.
 */
class FakeMoviesByGenreRepository : MoviesByGenreRepository {

    var moviesByGenre: Map<Int, List<Movie>> = emptyMap()

    /** (genreId, language) de cada consulta, en orden. Incluye el language efectivo. */
    val requested = mutableListOf<Pair<Int, String>>()

    override fun getMoviesByGenre(
        genreId: Int,
        language: String
    ): Flow<PagingData<Movie>> {
        requested += genreId to language
        return flowOf(PagingData.from(moviesByGenre[genreId].orEmpty()))
    }
}