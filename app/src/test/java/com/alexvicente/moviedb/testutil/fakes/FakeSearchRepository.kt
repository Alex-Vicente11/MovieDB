package com.alexvicente.moviedb.testutil.fakes

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.search.domain.repository.SearchRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * `result` se usa para cualquier query; `respondTo(query, flow)` fija una respuesta
 * distinta para una query concreta (p. ej. "ba" lenta y "bat" inmediata, para probar
 * la cancelación). Acepta cualquier Flow, así que un test puede usar `flow { delay(...) }`.
 *
 * Por defecto devuelve Success con lista vacía.
 */
class FakeSearchRepository : SearchRepository {

    var result: Flow<Resource<List<Movie>>> = flowOf(Resource.Success(emptyList()))

    private val resultsByQuery = mutableMapOf<String, Flow<Resource<List<Movie>>>>()

    /** Queries recibidas, ya tal como llegan al repositorio (después del trim del use case). */
    val requested = mutableListOf<String>()

    fun respondTo(query: String, flow: Flow<Resource<List<Movie>>>) {
        resultsByQuery[query] = flow
    }

    override fun searchMovies(query: String): Flow<Resource<List<Movie>>> {
        requested += query
        return resultsByQuery[query] ?: result
    }
}