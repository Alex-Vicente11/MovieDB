package com.alexvicente.moviedb.features.genres.data.repository

import com.alexvicente.moviedb.core.data.remote.dto.GenreDto
import com.alexvicente.moviedb.core.data.util.AppError
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Genre
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.genres.data.remote.api.GenresApi
import com.alexvicente.moviedb.features.genres.data.remote.dto.GenresResponseDto
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * GenresRepositoryImpl ya relanza CancellationException: es el modelo que siguen los demas
 * repositorios. El test de cancelacion lo fija para que nadie lo quite.
 */
class GenresRepositoryImplTest {

    private lateinit var api: GenresApi
    private lateinit var repository: GenresRepositoryImpl

    @Before
    fun setUp() {
        api = mockk()
        repository = GenresRepositoryImpl(api)
    }

    @Test
    fun whenApiSucceeds_returnsMappedGenresInApiOrder() = runTest {
        // Given - el primer nombre trae espacios: el mapeo del dominio los recorta
        coEvery { api.getGenres(any()) } returns GenresResponseDto(
            genres = listOf(
                GenreDto(id = 28, name = "  Action  "),
                GenreDto(id = 12, name = "Adventure")
            )
        )

        // When
        val result = repository.getGenres()

        // Then
        assertThat(result).isEqualTo(
            Resource.Success(
                listOf(
                    Genre(id = 28, name = "Action"),
                    Genre(id = 12, name = "Adventure")
                )
            )
        )
    }

    @Test
    fun whenApiThrowsHttpException_returnsErrorWithMappedServerError() = runTest {
        // Given
        val http = HttpException(Response.error<Any>(500, "Server error".toResponseBody()))
        coEvery { api.getGenres(any()) } throws http

        // When
        val result = repository.getGenres()

        // Then
        assertThat(result).isEqualTo(
            Resource.Error<List<Genre>>(
                message = Constants.ERROR_SERVER,
                error = AppError.Server(500, Constants.ERROR_SERVER)
            )
        )
    }

    @Test
    fun whenApiThrowsIOException_returnsErrorWithNetworkError() = runTest {
        // Given
        coEvery { api.getGenres(any()) } throws IOException("No network")

        // When
        val result = repository.getGenres()

        // Then
        assertThat(result).isEqualTo(
            Resource.Error<List<Genre>>(
                message = Constants.ERROR_NETWORK,
                error = AppError.Network(Constants.ERROR_NETWORK)
            )
        )
    }

    // Si se quita el catch de CancellationException, el catch generico la atrapa y devuelve Error.
    @Test
    fun whenCoroutineIsCancelled_cancellationIsNotSwallowed() = runTest {
        // Given
        coEvery { api.getGenres(any()) } throws CancellationException("cancelled")

        // When
        val outcome = runCatching { repository.getGenres() }

        // Then
        assertThat(outcome.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
    }
}