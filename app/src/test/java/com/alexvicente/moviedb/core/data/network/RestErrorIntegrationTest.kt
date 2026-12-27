package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.core.data.util.AppError
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Genre
import com.alexvicente.moviedb.core.util.Constants
import com.alexvicente.moviedb.features.genres.data.remote.api.GenresApi
import com.alexvicente.moviedb.features.genres.data.repository.GenresRepositoryImpl
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Fallos reales de Retrofit y OkHttp hasta el error que ve el usuario. ErrorMapperTest prueba cada
 * rama con excepciones creadas a mano; aquí se comprueba que la red produce esas excepciones.
 *
 * Se prueba con GenresRepositoryImpl, el más simple de los repositorios REST que piden datos una sola vez:
 * todos ellos usan el mismo Retrofit y el mismo ErrorMapper. Las listas de Paging no pasan por ErrorMapper:
 * su PagingSource entrega la excepción.
 */
class RestErrorIntegrationTest {

    @get:Rule
    val rest = MockRestServerRule()

    private suspend fun GenresApi.request(): Resource<List<Genre>> = GenresRepositoryImpl(this).getGenres()

    private fun assertError(result: Resource<List<Genre>>, error: AppError, message: String) {
        assertThat(result).isEqualTo(Resource.Error<List<Genre>>(message = message, error = error))
    }

    // -- Códigos HTTP. El cuerpo tiene la forma de los errores de TMDB ---------------------

    private fun enqueueHttpError(code: Int) {
        rest.server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setBody("""{"success": false, "status_code": 7, "status_message": "Error"}""")
        )
    }

    @Test
    fun whenServerReturns401_resultIsUnauthorized() = runTest {
        enqueueHttpError(401)

        val result = rest.api(GenresApi::class.java).request()

        assertError(result, AppError.Unauthorized(Constants.ERROR_AUTH), Constants.ERROR_AUTH)
    }

    @Test
    fun whenServerReturns404_resultIsNotFound() = runTest {
        enqueueHttpError(404)

        val result = rest.api(GenresApi::class.java).request()

        assertError(result, AppError.NotFound(Constants.ERROR_NOT_FOUND), Constants.ERROR_NOT_FOUND)
    }

    @Test
    fun whenServerReturns500_resultIsServerError() = runTest {
        enqueueHttpError(500)

        val result = rest.api(GenresApi::class.java).request()

        assertError(result, AppError.Server(500, Constants.ERROR_SERVER), Constants.ERROR_SERVER)
    }

    // -- Sin una respuesta válida ----------------------------------------------------------

    @Test
    fun whenServerIsUnreachable_resultIsNetworkError() = runTest {
        val api = rest.api(GenresApi::class.java)
        rest.server.shutdown()

        val result = api.request()

        assertError(result, AppError.Network(Constants.ERROR_NETWORK), Constants.ERROR_NETWORK)
    }

    // Caracterización: el servidor recibió la petición y hay conexión, pero un timeout se muestra como
    // "Sin conexión". Hay un pendiente para distinguirlos.
    @Test
    fun whenServerDoesNotAnswer_resultIsNetworkErrorLikeNoConnection() = runTest {
        rest.server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val api = rest.api(GenresApi::class.java) { readTimeout(200, TimeUnit.MILLISECONDS) }

        val result = api.request()

        assertError(result, AppError.Network(Constants.ERROR_NETWORK), Constants.ERROR_NETWORK)
        assertThat(rest.server.requestCount).isEqualTo(1)
    }

    // Caracterización: un 200 con HTML (el portal de una red Wi-Fi, un proxy) también se muestra como
    // "Sin conexión", porque la excepción de Gson para un JSON mal formado es una IOException.
    @Test
    fun whenServerReturnsHtmlWith200_resultIsNetworkError() = runTest {
        rest.server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody("<html><body>Inicia sesión en la red</body></html>")
        )

        val result = rest.api(GenresApi::class.java).request()

        assertError(result, AppError.Network(Constants.ERROR_NETWORK), Constants.ERROR_NETWORK)
    }
}