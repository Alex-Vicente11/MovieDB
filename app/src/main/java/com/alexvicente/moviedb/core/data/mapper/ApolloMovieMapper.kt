package com.alexvicente.moviedb.core.data.mapper

import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.graphql.PopularMoviesQuery

object ApolloMovieMapper {

    fun PopularMoviesQuery.PopularMovie.toDomain(): Movie {
        return Movie(
            id = this.id,
            title = this.title.trim(),
            overview = this.overview.trim().ifBlank { Constants.DEFAULT_OVERVIEW },
            posterPath = this.posterPath,
            backdropPath = this.backdropPath,
            voteAverage = this.voteAverage,
            voteCount = this.voteCount,
            releaseDate = this.releaseDate.trim(),
            popularity = this.popularity
        )
    }

    fun List<PopularMoviesQuery.PopularMovie>.toDomain(): List<Movie> {
        return this.map { it.toDomain() }
    }
}