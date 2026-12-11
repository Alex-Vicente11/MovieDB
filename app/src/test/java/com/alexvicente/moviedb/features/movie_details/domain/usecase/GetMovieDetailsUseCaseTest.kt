package com.alexvicente.moviedb.features.movie_details.domain.usecase

import app.cash.turbine.test
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.testutil.extensions.awaitError
import com.alexvicente.moviedb.testutil.extensions.awaitLoading
import com.alexvicente.moviedb.testutil.extensions.awaitSuccess
import com.alexvicente.moviedb.testutil.factories.MovieDetailsFactory
import com.alexvicente.moviedb.testutil.factories.ResourceFactory
import com.alexvicente.moviedb.testutil.fakes.FakeMovieDetailsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * Contrato propio del use case: valida el id (<= 0 es inválido) y delega en el repositorio
 * sin tocar lo que este emite.
 *
 * FakeMovieDetailsRepository registra el id en getMovieDetails(), que se llama al invocar el
 * use case (no al colectar): por eso los tests de delegación no necesitan colectar.
 * El flow del fake no tiene replay: se colecta (Turbine) ANTES de emitir.
 */
class GetMovieDetailsUseCaseTest {

    private lateinit var fakeRepository: FakeMovieDetailsRepository
    private lateinit var useCase: GetMovieDetailsUseCase

    @Before
    fun setUp() {
        fakeRepository = FakeMovieDetailsRepository()
        useCase = GetMovieDetailsUseCase(fakeRepository)
    }

    @Test
    fun whenMovieIdIsValid_requestsThatIdFromRepository() {
        // When
        useCase(42)

        // Then
        assertThat(fakeRepository.requestedIds).containsExactly(42)
    }

    // Frontera: el 1 es el menor id válido
    @Test
    fun whenMovieIdIsOne_reachesRepository() {
        // When
        useCase(1)

        // Then
        assertThat(fakeRepository.requestedIds).containsExactly(1)
    }

    @Test
    fun whenMovieIdIsZero_emitsInvalidIdErrorWithoutCallingRepository() = runTest {
        // When / Then
        useCase(0).test {
            awaitError { message ->
                assertThat(message).isEqualTo(Constants.ERROR_INVALID_ID)
            }
            awaitComplete()
        }
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    @Test
    fun whenMovieIdIsNegative_emitsInvalidIdError() = runTest {
        // When / Then
        useCase(-5).test {
            awaitError { message ->
                assertThat(message).isEqualTo(Constants.ERROR_INVALID_ID)
            }
            awaitComplete()
        }
        assertThat(fakeRepository.requestedIds).isEmpty()
    }

    @Test
    fun whenRepositoryEmitsLoadingSuccessAndError_passesThemThroughInOrder() = runTest {
        // Given
        val details = MovieDetailsFactory.createMovieDetails(id = 42)

        // When / Then - se colecta antes de emitir: el flow del fake no tiene replay
        useCase(42).test {
            val source = fakeRepository.flowFor(42)
            assertThat(source.subscriptionCount.value).isEqualTo(1)

            source.emit(ResourceFactory.loading())
            source.emit(Resource.Success(details))
            source.emit(Resource.Error(Constants.ERROR_NETWORK))

            awaitLoading()
            awaitSuccess { data -> assertThat(data).isEqualTo(details) }
            awaitError { message -> assertThat(message).isEqualTo(Constants.ERROR_NETWORK) }

            cancelAndIgnoreRemainingEvents()
        }
    }
}