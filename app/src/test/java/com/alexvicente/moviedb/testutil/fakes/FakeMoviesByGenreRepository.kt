package com.alexvicente.moviedb.testutil.fakes

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.genres.domain.repository.MoviesByGenreRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * PagingData lleva sourceLoadStates en
 * "reposo" (NotLoading). Sin ellos, quien lee la lista con asSnapshot() o con un
 * LazyPagingItems se queda esperando a que el refresh termine y la lista nunca aparece.
 *
 * El flow emite un solo PagingData y NO termina (awaitCancellation), igual que un Pager
 * real. Con un flow finito, flatMapLatest y flatMapConcat se comportarían igual y los
 * tests no detectarían un cambio de operador.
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
        return flow {
            emit(
                PagingData.from(
                    data = moviesByGenre[genreId].orEmpty(),
                    sourceLoadStates = IDLE_LOAD_STATES
                )
            )
            awaitCancellation()
        }
    }

    private companion object {
        val IDLE_LOAD_STATES = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = false),
            prepend = LoadState.NotLoading(endOfPaginationReached = true),
            append = LoadState.NotLoading(endOfPaginationReached = true)
        )
    }
}