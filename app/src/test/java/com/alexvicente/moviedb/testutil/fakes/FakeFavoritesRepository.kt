package com.alexvicente.moviedb.testutil.fakes

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.favorites.domain.model.Favorite
import com.alexvicente.moviedb.features.favorites.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart

/**
 * Fake con estado: la lista de favoritos vive en un MutableStateFlow, igual que Room
 * (el flow no termina y re-emite cuando la tabla cambia). Así `isFavoriteRepo(id)` se
 * deriva de la lista y los tests pueden comprobar que add/remove cambian el estado de verdad.
 *
 * Si `addResult` / `removeResult` no es Success, la lista NO cambia (el repositorio real
 * tampoco habría escrito nada).
 */
class FakeFavoritesRepository : FavoritesRepository {

    private val favorites = MutableStateFlow<List<Favorite>>(emptyList())

    var addResult: Resource<Unit> = Resource.Success(Unit)
    var removeResult: Resource<Unit> = Resource.Success(Unit)

    /** Películas recibidas por addFavoriteRepo, en orden. */
    val addedMovies = mutableListOf<Movie>()

    /** Ids recibidos por removeFavoriteRepo, en orden. */
    val removedIds = mutableListOf<Int>()

    /**
     * Collectors vivos de isFavoriteRepo(). Permite comprobar que el ViewModel cancela
     * el collector anterior sin inventar un flow ad hoc en cada test.
     */
    var activeIsFavoriteCollectors: Int = 0
        private set

    val currentFavorites: List<Favorite>
        get() = favorites.value

    // Determinista: cada alta recibe un addedAt mayor que el anterior
    private var nextAddedAt = 1_700_000_000_000L

    fun setFavorites(list: List<Favorite>) {
        favorites.value = list
    }

    override fun getAllFavoritesRepo(): Flow<List<Favorite>> = favorites.asStateFlow()

    override fun isFavoriteRepo(movieId: Int): Flow<Boolean> =
        favorites
            .map { list -> list.any { it.id == movieId } }
            .onStart { activeIsFavoriteCollectors++ }
            .onCompletion { activeIsFavoriteCollectors-- }

    override suspend fun addFavoriteRepo(movie: Movie): Resource<Unit> {
        addedMovies += movie
        if (addResult is Resource.Success) {
            // El más reciente primero. Es una aproximación del mapper real: solo
            // sirve para que el estado cambie, no para probar el mapeo.
            favorites.value = listOf(movie.toFavorite()) +
                    favorites.value.filterNot { it.id == movie.id }
        }
        return addResult
    }

    override suspend fun removeFavoriteRepo(movieId: Int): Resource<Unit> {
        removedIds += movieId
        if (removeResult is Resource.Success) {
            favorites.value = favorites.value.filterNot { it.id == movieId }
        }
        return removeResult
    }

    private fun Movie.toFavorite() = Favorite(
        id = id,
        title = title,
        posterPath = posterPath,
        voteAverage = voteAverage,
        releaseDate = releaseDate,
        overview = overview,
        addedAt = nextAddedAt++
    )
}