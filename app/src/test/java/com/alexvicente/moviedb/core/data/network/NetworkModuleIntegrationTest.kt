package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.features.genres.data.remote.api.GenresApi
import com.alexvicente.moviedb.testutil.rules.MockRestServerRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * La configuración de NetworkModule que los demás tests REST no ven: MockRestServerRule reemplaza el
 * host, y el test de timeout acorta el suyo.
 *
 * El certificate pinning no se cubre: MockWebServer responde por HTTP en localhost.
 */
class NetworkModuleIntegrationTest {

    @get:Rule
    val rest = MockRestServerRule()

    @Test
    fun whenRetrofitIsProvided_baseUrlPointsToTmdbV3() {
        val retrofit = NetworkModule.provideRetrofit(rest.client)

        assertThat(retrofit.baseUrl().toString()).isEqualTo("https://api.themoviedb.org/3/")
    }

    @Test
    fun whenOkHttpClientIsProvided_everyTimeoutIs30Seconds() {
        assertThat(rest.client.connectTimeoutMillis).isEqualTo(30_000)
        assertThat(rest.client.readTimeoutMillis).isEqualTo(30_000)
        assertThat(rest.client.writeTimeoutMillis).isEqualTo(30_000)
    }

    // AuthInterceptorTest prueba el interceptor; esto prueba que el cliente de producción lo lleva.
    @Test
    fun whenRestApiIsCalled_requestCarriesTheToken() = runTest {
        rest.enqueueJson("{}")

        rest.api(GenresApi::class.java).getGenres()

        assertThat(rest.server.takeRequest().getHeader("Authorization"))
            .isEqualTo("Bearer token-de-prueba")
    }
}
