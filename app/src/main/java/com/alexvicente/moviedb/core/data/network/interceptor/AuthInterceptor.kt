package com.alexvicente.moviedb.core.data.network.interceptor

import com.alexvicente.moviedb.core.data.network.NetworkConfig.CONTENT_TYPE_JSON
import com.alexvicente.moviedb.core.data.network.NetworkConfig.HEADER_ACCEPT
import com.alexvicente.moviedb.core.data.network.NetworkConfig.HEADER_AUTHORIZATION
import com.alexvicente.moviedb.core.data.network.NetworkConfig.Pins.TMDB_HOST
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Añade las cabeceras de TMDB solo a las peticiones que van a [tmdbHost].
 *
 * Retrofit y Apollo comparten el OkHttpClient: sin este filtro, el token también saldría hacia el proxy
 * de GraphQL, que no lo necesita. Los tests pasan el host de MockWebServer.
 */
class AuthInterceptor(
    private val accessToken: String,
    private val tmdbHost: String = TMDB_HOST
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        if (originalRequest.url.host != tmdbHost) return chain.proceed(originalRequest)

        val newRequest = originalRequest.newBuilder()
            .addHeader(HEADER_AUTHORIZATION, "Bearer $accessToken")
            .addHeader(HEADER_ACCEPT, CONTENT_TYPE_JSON)
            .build()

        return chain.proceed(newRequest)
    }
}