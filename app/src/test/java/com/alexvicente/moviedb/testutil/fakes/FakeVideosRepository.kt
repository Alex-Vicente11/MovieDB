package com.alexvicente.moviedb.testutil.fakes

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.alexvicente.moviedb.features.videos.domain.repository.VideosRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * un MutableSharedFlow por id, sin orden
 * impuesto. Sin replay: dejar que el ViewModel empiece a colectar antes de emitir.
 */
class FakeVideosRepository : VideosRepository {

    private val flows = mutableMapOf<Int, MutableSharedFlow<Resource<List<Video>>>>()

    /** Ids pedidos a getMovieVideos, en orden. */
    val requestedIds = mutableListOf<Int>()

    fun flowFor(movieId: Int): MutableSharedFlow<Resource<List<Video>>> =
        flows.getOrPut(movieId) { MutableSharedFlow(extraBufferCapacity = 16) }

    override fun getMovieVideos(movieId: Int): Flow<Resource<List<Video>>> {
        requestedIds += movieId
        return flowFor(movieId)
    }
}