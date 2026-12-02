package com.alexvicente.moviedb.testutil.fakes

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.features.movie_details.domain.model.MovieDetails
import com.alexvicente.moviedb.features.movie_details.domain.repository.MovieDetailsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Un MutableSharedFlow por id: el test decide qué se emite y cuándo, incluido Loading.
 * El fake no impone ningún orden de emisiones.
 *
 * Sin replay: hay que dejar que el ViewModel empiece a colectar (advanceUntilIdle) ANTES
 * de emitir, o la emisión se pierde. `flowFor(id).subscriptionCount.value` dice cuántos
 * collectors siguen vivos para ese id (0 = el ViewModel canceló la colección).
 */
class FakeMovieDetailsRepository : MovieDetailsRepository {

    private val flows = mutableMapOf<Int, MutableSharedFlow<Resource<MovieDetails>>>()

    /** Ids pedidos a getMovieDetails, en orden. */
    val requestedIds = mutableListOf<Int>()

    fun flowFor(movieId: Int): MutableSharedFlow<Resource<MovieDetails>> =
        flows.getOrPut(movieId) { MutableSharedFlow(extraBufferCapacity = 16) }

    override fun getMovieDetails(movieId: Int): Flow<Resource<MovieDetails>> {
        requestedIds += movieId
        return flowFor(movieId)
    }
}