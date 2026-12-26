package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.core.data.remote.dto.GenreDto
import com.alexvicente.moviedb.core.data.remote.dto.MovieDto
import com.alexvicente.moviedb.core.data.remote.dto.MovieResponseDto
import com.alexvicente.moviedb.features.genres.data.remote.api.GenresApi
import com.alexvicente.moviedb.features.movie_details.data.remote.api.MovieDetailsApi
import com.alexvicente.moviedb.features.movie_details.data.remote.dto.MovieDetailsDto
import com.alexvicente.moviedb.features.search.data.remote.api.SearchApi
import com.alexvicente.moviedb.features.tv_series.data.remote.api.TvSeriesApi
import com.alexvicente.moviedb.features.tv_series.data.remote.dto.TvSeriesDto
import com.alexvicente.moviedb.features.tv_series.data.remote.dto.TvSeriesResponseDto
import com.alexvicente.moviedb.features.videos.data.remote.api.VideosApi
import com.alexvicente.moviedb.features.videos.data.remote.dto.VideoDto
import com.alexvicente.moviedb.features.videos.data.remote.dto.VideoResponseDto
import com.alexvicente.moviedb.testutil.Fixtures
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * Una respuesta 200 pasa por el Retrofit y el Gson de producción hasta el DTO.
 *
 * Con un campo mal nombrado Gson no falla: deja null, 0 o false. Por eso se comprueban todos los
 * campos y ninguno usa esos valores; los booleanos van en true aunque en TMDB suelan ser false.
 *
 * Los créditos de una serie no están aquí porque TvSeriesCreditsContractTest ya cubre sus campos.
 * De detalle y temporada solo se comprueba lo que sus tests de contrato no miran.
 */
class RestResponseIntegrationTest {

    @get:Rule
    val rest = MockRestServerRule()

    // -- Películas ---------------------------------------------------------------------

    @Test
    fun whenMoviePageIsReceived_parsesEveryField() = runTest {
        rest.enqueueJson(
            """
            {"page": 2, "total_pages": 7, "total_results": 130,
             "results": [{"id": 27205, "title": "El origen", "overview": "Un ladrón de sueños",
                          "poster_path": "/poster.jpg", "backdrop_path": "/backdrop.jpg",
                          "vote_average": 8.4, "vote_count": 36000, "release_date": "2010-07-15",
                          "popularity": 91.5, "adult": true, "original_language": "en",
                          "original_title": "Inception", "video": true, "genre_ids": [28, 878]}]}
            """.trimIndent()
        )

        val response = rest.api(SearchApi::class.java).searchMovies(query = "origen")

        assertThat(response).isEqualTo(
            MovieResponseDto(
                page = 2,
                results = listOf(
                    MovieDto(
                        id = 27205,
                        title = "El origen",
                        overview = "Un ladrón de sueños",
                        posterPath = "/poster.jpg",
                        backdropPath = "/backdrop.jpg",
                        voteAverage = 8.4,
                        voteCount = 36000,
                        releaseDate = "2010-07-15",
                        popularity = 91.5,
                        adult = true,
                        originalLanguage = "en",
                        originalTitle = "Inception",
                        video = true,
                        genreIds = listOf(28, 878)
                    )
                ),
                totalPages = 7,
                totalResults = 130
            )
        )
    }

    @Test
    fun whenMovieDetailsAreReceived_parsesEveryField() = runTest {
        rest.enqueueJson(
            """
            {"id": 27205, "title": "El origen", "overview": "Un ladrón de sueños",
             "poster_path": "/poster.jpg", "backdrop_path": "/backdrop.jpg",
             "vote_average": 8.4, "vote_count": 36000, "release_date": "2010-07-15",
             "popularity": 91.5, "runtime": 148, "budget": 160000000, "revenue": 3000000000,
             "genres": [{"id": 28, "name": "Acción"}], "tagline": "Tu mente es la escena del crimen",
             "status": "Released", "homepage": "https://example.com/origen", "imdb_id": "tt1375666",
             "original_language": "en", "original_title": "Inception", "adult": true}
            """.trimIndent()
        )

        val details = rest.api(MovieDetailsApi::class.java).getMovieDetails(movieId = 27205)

        assertThat(details).isEqualTo(
            MovieDetailsDto(
                id = 27205,
                title = "El origen",
                overview = "Un ladrón de sueños",
                posterPath = "/poster.jpg",
                backdropPath = "/backdrop.jpg",
                voteAverage = 8.4,
                voteCount = 36000,
                releaseDate = "2010-07-15",
                popularity = 91.5,
                runtime = 148,
                budget = 160_000_000L,
                revenue = 3_000_000_000L, // no cabe en un Int
                genres = listOf(GenreDto(id = 28, name = "Acción")),
                tagline = "Tu mente es la escena del crimen",
                status = "Released",
                homepage = "https://example.com/origen",
                imdbId = "tt1375666",
                originalLanguage = "en",
                originalTitle = "Inception",
                adult = true
            )
        )
    }

    @Test
    fun whenMovieVideosAreReceived_parsesEveryField() = runTest {
        rest.enqueueJson(
            """
            {"id": 27205,
             "results": [{"iso_639_1": "es", "iso_3166_1": "MX", "name": "Tráiler oficial",
                          "key": "VftMccvBNkE", "site": "YouTube", "size": 1080, "type": "Trailer",
                          "official": true, "published_at": "2020-10-03T03:29:33.000Z",
                          "id": "60553382eec4f3003e8498bc"}]}
            """.trimIndent()
        )

        val response = rest.api(VideosApi::class.java).getMovieVideos(movieId = 27205)

        assertThat(response).isEqualTo(
            VideoResponseDto(
                id = 27205,
                results = listOf(
                    VideoDto(
                        language = "es",
                        country = "MX",
                        name = "Tráiler oficial",
                        key = "VftMccvBNkE",
                        site = "YouTube",
                        size = 1080,
                        type = "Trailer",
                        official = true,
                        publishedAt = "2020-10-03T03:29:33.000Z",
                        id = "60553382eec4f3003e8498bc"
                    )
                )
            )
        )
    }

    @Test
    fun whenGenresAreReceived_parsesEveryField() = runTest {
        rest.enqueueJson("""{"genres": [{"id": 28, "name": "Acción"}, {"id": 18, "name": "Drama"}]}""")

        val response = rest.api(GenresApi::class.java).getGenres()

        assertThat(response.genres)
            .containsExactly(GenreDto(id = 28, name = "Acción"), GenreDto(id = 18, name = "Drama"))
            .inOrder()
    }

    // -- Series ------------------------------------------------------------------------

    @Test
    fun whenSeriesPageIsReceived_parsesEveryField() = runTest {
        rest.enqueueJson(
            """
            {"page": 2, "total_pages": 9, "total_results": 170,
             "results": [{"id": 87108, "name": "Chernobyl", "overview": "Una catástrofe",
                          "poster_path": "/poster.jpg", "backdrop_path": "/backdrop.jpg",
                          "vote_average": 8.7, "vote_count": 8471, "first_air_date": "2019-05-06",
                          "popularity": 36.5}]}
            """.trimIndent()
        )

        val response = rest.api(TvSeriesApi::class.java).getPopularTvSeries(page = 2)

        assertThat(response).isEqualTo(
            TvSeriesResponseDto(
                page = 2,
                results = listOf(
                    TvSeriesDto(
                        id = 87108,
                        name = "Chernobyl",
                        overview = "Una catástrofe",
                        posterPath = "/poster.jpg",
                        backdropPath = "/backdrop.jpg",
                        voteAverage = 8.7,
                        voteCount = 8471,
                        firstAirDate = "2019-05-06",
                        popularity = 36.5
                    )
                ),
                totalPages = 9,
                totalResults = 170
            )
        )
    }

    @Test
    fun whenSeriesDetailsAreReceived_parsesFieldsNotCoveredByTheContractTest() = runTest {
        rest.enqueueJson(Fixtures.read("tv_series/tv_series_details_1416.json"))

        val details = rest.api(TvSeriesApi::class.java).getTvSeriesDetails(seriesId = 1416)

        assertThat(details.overview).startsWith("La vida de Meredith Grey")
        assertThat(details.posterPath).isEqualTo("/zOHJKejyjmfu32PdMlXGZKyy3fq.jpg")
        assertThat(details.backdropPath).isEqualTo("/A4NwkQXTXElE5iAsne5RpvS8R2Z.jpg")
        assertThat(details.voteAverage).isEqualTo(8.2)
        assertThat(details.voteCount).isEqualTo(11107)
        assertThat(details.firstAirDate).isEqualTo("2005-03-27")

        val firstSeason = checkNotNull(details.seasons).single { it.seasonNumber == 1 }
        assertThat(firstSeason.id).isEqualTo(3718)
        assertThat(firstSeason.overview).startsWith("Meredith Grey es una brillante interna")
        assertThat(firstSeason.posterPath).isEqualTo("/2TLsyWY5R50wstsDYTlytl8cxVh.jpg")
        assertThat(firstSeason.airDate).isEqualTo("2005-03-27")
        assertThat(firstSeason.voteAverage).isEqualTo(7.8)
    }

    @Test
    fun whenSeasonIsReceived_parsesFieldsNotCoveredByTheContractTest() = runTest {
        rest.enqueueJson(Fixtures.read("tv_series/tv_season_details_1416_1.json"))

        val season = rest.api(TvSeriesApi::class.java).getTvSeasonDetails(series = 1416, seasonNumber = 1)

        assertThat(season.id).isEqualTo(3718)
        assertThat(season.posterPath).isEqualTo("/2TLsyWY5R50wstsDYTlytl8cxVh.jpg")
        assertThat(season.voteAverage).isEqualTo(7.8)

        val firstEpisode = checkNotNull(season.episodes).first()
        assertThat(firstEpisode.voteAverage).isEqualTo(7.687)
        assertThat(firstEpisode.voteCount).isEqualTo(75)
        assertThat(firstEpisode.airDate).isEqualTo("2005-03-27")
        assertThat(firstEpisode.overview).startsWith("Meredith Grey se inscribe")
    }
}
