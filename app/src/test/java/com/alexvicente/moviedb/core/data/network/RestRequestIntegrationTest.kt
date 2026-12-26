package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.features.genres.data.remote.api.GenresApi
import com.alexvicente.moviedb.features.genres.data.remote.api.MoviesByGenreApi
import com.alexvicente.moviedb.features.movie_details.data.remote.api.MovieDetailsApi
import com.alexvicente.moviedb.features.search.data.remote.api.SearchApi
import com.alexvicente.moviedb.features.tv_series.data.remote.api.TvSeriesApi
import com.alexvicente.moviedb.features.videos.data.remote.api.VideosApi
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Lo que cada endpoint REST envía a TMDB: método, ruta y query, vistos desde el servidor.
 *
 * Rutas y nombres van como literales: son el contrato con TMDB. La query se compara completa, así
 * que un parámetro de más, de menos o con otro valor hace fallar el test; el orden no importa.
 */
class RestRequestIntegrationTest {

    @get:Rule
    val rest = MockRestServerRule()

    @Before
    fun setUp() {
        // Aquí no importa la respuesta: basta con un JSON que Gson pueda leer.
        rest.enqueueJson("{}")
    }

    private fun assertRequest(path: String, vararg query: Pair<String, String>) {
        val request = rest.server.takeRequest()
        val url = checkNotNull(request.requestUrl)

        assertThat(request.method).isEqualTo("GET")
        assertThat(url.encodedPath).isEqualTo(path)
        assertThat(url.queryParameterNames.associateWith { url.queryParameter(it) })
            .isEqualTo(mapOf(*query))
    }

    // -- Películas ---------------------------------------------------------------------

    // El texto con espacio y acento comprueba también que se codifica en la URL sin perderse.
    @Test
    fun whenMoviesAreSearched_sendsQueryLanguageAndFirstPage() = runTest {
        rest.api(SearchApi::class.java).searchMovies(query = "misión imposible")

        assertRequest(
            "/3/search/movie",
            "query" to "misión imposible", "language" to "es-MX", "page" to "1"
        )
    }

    @Test
    fun whenMovieDetailsAreRequested_sendsIdInPathAndLanguage() = runTest {
        rest.api(MovieDetailsApi::class.java).getMovieDetails(movieId = 27205)

        assertRequest("/3/movie/27205", "language" to "es-MX")
    }

    @Test
    fun whenMovieVideosAreRequested_sendsIdInPathAndLanguage() = runTest {
        rest.api(VideosApi::class.java).getMovieVideos(movieId = 27205)

        assertRequest("/3/movie/27205/videos", "language" to "es-MX")
    }

    @Test
    fun whenGenresAreRequested_sendsLanguage() = runTest {
        rest.api(GenresApi::class.java).getGenres()

        assertRequest("/3/genre/movie/list", "language" to "es-MX")
    }

    @Test
    fun whenMoviesByGenreAreRequested_sendsGenrePageLanguageAndOrder() = runTest {
        rest.api(MoviesByGenreApi::class.java).getMoviesByGenre(genreId = 28, page = 2)

        assertRequest(
            "/3/discover/movie",
            "with_genres" to "28", "page" to "2", "language" to "es-MX", "sort_by" to "popularity.desc"
        )
    }

    // -- Series ------------------------------------------------------------------------

    @Test
    fun whenPopularSeriesAreRequested_sendsPageAndLanguage() = runTest {
        rest.api(TvSeriesApi::class.java).getPopularTvSeries(page = 2)

        assertRequest("/3/tv/popular", "page" to "2", "language" to "es-MX")
    }

    @Test
    fun whenTopRatedSeriesAreRequested_sendsPageAndLanguage() = runTest {
        rest.api(TvSeriesApi::class.java).getTopRatedTvSeries(page = 2)

        assertRequest("/3/tv/top_rated", "page" to "2", "language" to "es-MX")
    }

    @Test
    fun whenSeriesDetailsAreRequested_sendsIdInPathAndLanguage() = runTest {
        rest.api(TvSeriesApi::class.java).getTvSeriesDetails(seriesId = 1416)

        assertRequest("/3/tv/1416", "language" to "es-MX")
    }

    @Test
    fun whenSeriesCreditsAreRequested_sendsIdInPathAndLanguage() = runTest {
        rest.api(TvSeriesApi::class.java).getTvSeriesCredits(seriesId = 1416)

        assertRequest("/3/tv/1416/credits", "language" to "es-MX")
    }

    // Serie y temporada llevan valores distintos: si se intercambian en la ruta, el test falla.
    @Test
    fun whenSeasonIsRequested_sendsSeriesAndSeasonInPathAndLanguage() = runTest {
        rest.api(TvSeriesApi::class.java).getTvSeasonDetails(series = 1416, seasonNumber = 23)

        assertRequest("/3/tv/1416/season/23", "language" to "es-MX")
    }
}
