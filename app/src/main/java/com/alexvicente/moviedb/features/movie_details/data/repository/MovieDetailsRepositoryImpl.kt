package com.alexvicente.moviedb.features.movie_details.data.repository

import com.alexvicente.moviedb.core.data.local.dao.MovieDetailsDao
import com.alexvicente.moviedb.core.data.local.entity.MovieDetailsEntity
import com.alexvicente.moviedb.core.data.local.mapper.toDomain
import com.alexvicente.moviedb.core.data.local.mapper.toEntity
import com.alexvicente.moviedb.core.data.mapper.MovieMapper.toDomain
import com.alexvicente.moviedb.core.data.util.ErrorMapper
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.data.util.saveToCache
import com.alexvicente.moviedb.core.data.util.toUserMessage
import com.alexvicente.moviedb.features.movie_details.data.remote.api.MovieDetailsApi
import com.alexvicente.moviedb.features.movie_details.domain.model.MovieDetails
import com.alexvicente.moviedb.features.movie_details.domain.repository.MovieDetailsRepository
import com.google.gson.JsonParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val CACHE_TIMEOUT_MS = 30 * 60 * 1000L

// toDomain() lanza JsonParseException si genres_json esta corrupto
private fun MovieDetailsEntity.toDomainOrNull(): MovieDetails? =
    try {
        toDomain()
    } catch (e: JsonParseException) {
        null
    }

class MovieDetailsRepositoryImpl @Inject constructor(
    private val api: MovieDetailsApi,
    private val movieDetailsDao: MovieDetailsDao
) : MovieDetailsRepository {

    override fun getMovieDetails(movieId: Int): Flow<Resource<MovieDetails>> = flow {

        emit(Resource.Loading())

        val cachedEntity = movieDetailsDao.getMovieDetails(movieId)
        // Una cache ilegible cuenta como ausente: se pide la red y nunca se emite dato corrupto
        val cached = cachedEntity?.toDomainOrNull()
        val isCacheValid = cachedEntity != null && cached != null &&
                (System.currentTimeMillis() - cachedEntity.cachedAt < CACHE_TIMEOUT_MS)

        if (isCacheValid) {
            emit(Resource.Success(cached))
            return@flow
        }

        try {
            val movieDetails = api.getMovieDetails(movieId = movieId).toDomain()
            saveToCache { movieDetailsDao.insertMovieDetails(movieDetails.toEntity()) }
            emit(Resource.Success(movieDetails))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) {
                emit(Resource.Success(cached))
            } else {
                val error = ErrorMapper.map(e)
                emit(Resource.Error(error.toUserMessage(), error = error))
            }
        }
    }.flowOn(Dispatchers.IO)
}