package com.alexvicente.moviedb.core.data.local.mapper

import com.alexvicente.moviedb.core.data.local.entity.FavoriteEntity
import com.alexvicente.moviedb.core.data.local.entity.MovieDetailsEntity
import com.alexvicente.moviedb.core.data.local.entity.MovieEntity
import com.alexvicente.moviedb.core.data.local.entity.VideoEntity
import com.alexvicente.moviedb.core.domain.model.Genre
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.favorites.domain.model.Favorite
import com.alexvicente.moviedb.features.movie_details.domain.model.MovieDetails
import com.alexvicente.moviedb.features.videos.domain.model.Video
import com.google.gson.GsonBuilder
import com.google.gson.JsonSyntaxException
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken

// Gson solo consulta esta estrategia en los campos sin @SerializedName. Al lanzar, impide guardar con claves que
// dependan de R8: si alguien vuelve a serializar Genre, fallan los tests JVM.
private val gson = GsonBuilder()
    .setFieldNamingStrategy { field -> error("Falta @SerializedName en ${field.name}") }
    .create()

// --- Movie <-> MovieEntity ---
fun MovieEntity.toDomain(): Movie = Movie(
    id = id,
    title = title,
    overview = overview,
    posterPath = posterPath,
    backdropPath = backdropPath,
    voteAverage = voteAverage,
    voteCount = voteCount,
    releaseDate = releaseDate,
    popularity = popularity
)

fun Movie.toEntity(isPopular: Boolean = false): MovieEntity = MovieEntity(
    id = id,
    title = title,
    overview = overview,
    posterPath = posterPath,
    backdropPath = backdropPath,
    voteAverage = voteAverage,
    voteCount = voteCount,
    releaseDate = releaseDate,
    popularity = popularity,
    isPopular = isPopular,
    cachedAt = System.currentTimeMillis()
)

fun List<Movie>.toEntity(isPopular: Boolean = false): List<MovieEntity> =
    map { it.toEntity(isPopular) }


// --- MovieDetails <-> MovieDetailsEntity ---

// Formato de genres_json. @SerializedName fija las claves: sin el, R8 las renombra en cada compilacion.
// Los campos son nullable porque Gson no respeta la nulabilidad de Kotlin.
private data class CachedGenre(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("name") val name: String? = null
)

// Un genero incompleto hace ilegible toda la cache: el repositorio la descarta y pide la red.
private fun CachedGenre?.toGenre(): Genre {
    val id = this?.id
    val name = this?.name
    if (id == null || name == null) throw JsonSyntaxException("genres_json ilegible")
    return Genre(id = id, name = name)
}

fun MovieDetailsEntity.toDomain(): MovieDetails {
    val cachedGenresType = object : TypeToken<List<CachedGenre?>>() {}.type
    val cachedGenres: List<CachedGenre?> = gson.fromJson(genresJson, cachedGenresType) ?: emptyList()

    return MovieDetails(
        id = id,
        title = title,
        overview = overview,
        posterPath = posterPath,
        backdropPath = backdropPath,
        voteAverage = voteAverage,
        voteCount = voteCount,
        releaseDate = releaseDate,
        popularity = popularity,
        runtime = runtime,
        budget = budget,
        revenue = revenue,
        genres = cachedGenres.map { it.toGenre() },
        tagline = tagline
    )
}

fun MovieDetails.toEntity(): MovieDetailsEntity = MovieDetailsEntity(
    id = id,
    title = title,
    overview = overview,
    posterPath = posterPath,
    backdropPath = backdropPath,
    voteAverage = voteAverage,
    voteCount = voteCount,
    releaseDate = releaseDate,
    popularity = popularity,
    runtime = runtime,
    budget = budget,
    revenue = revenue,
    genresJson = gson.toJson(genres.map { CachedGenre(it.id, it.name) }),
    tagline = tagline,
    cachedAt = System.currentTimeMillis()
)

// ---Video <-> VideoEntity ---

fun VideoEntity.toDomain(): Video = Video(
    id = id,
    name = name,
    key = key,
    site = site,
    type = type,
    official = official,
    publishedAt = publishedAt,
    size = size,
    language = iso6391,
    country = iso31661
)

fun Video.toEntity(movieId: Int): VideoEntity = VideoEntity(
    id = id,
    movieId = movieId,
    name = name,
    key = key,
    site = site,
    type = type,
    official = official,
    publishedAt = publishedAt,
    size = size,
    iso6391 = language,
    iso31661 = country,
    cachedAt = System.currentTimeMillis()
)

fun List<Video>.toEntity(movieId: Int): List<VideoEntity> =
    map { it.toEntity(movieId) }

// --- Favorite <-> FavoriteEntity ---
fun FavoriteEntity.toDomain(): Favorite = Favorite(
    id = movieId,
    title = title,
    posterPath = posterPath,
    voteAverage = voteAverage,
    releaseDate = releaseDate,
    overview = overview,
    addedAt = addedAt
)

fun Movie.toFavoriteEntity(): FavoriteEntity = FavoriteEntity(
    movieId = id,
    title = title,
    posterPath = posterPath,
    voteAverage = voteAverage,
    releaseDate = releaseDate,
    overview = overview,
    addedAt = System.currentTimeMillis()
)
