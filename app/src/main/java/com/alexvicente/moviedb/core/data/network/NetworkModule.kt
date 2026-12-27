package com.alexvicente.moviedb.core.data.network

import com.alexvicente.moviedb.core.data.network.interceptor.AuthInterceptor
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.network.okHttpClient
import com.google.gson.GsonBuilder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideAuthInterceptor(): AuthInterceptor =
        AuthInterceptor(NetworkConfig.ACCESS_TOKEN)


    @Provides
    @Singleton
    fun provideCertificatePinner(): CertificatePinner {
        return CertificatePinner.Builder()
            .add(NetworkConfig.Pins.TMDB_HOST, NetworkConfig.Pins.TMDB_INTERMEDIATE)
            .add(NetworkConfig.Pins.TMDB_HOST, NetworkConfig.Pins.TMDB_LEAF)
            .add(NetworkConfig.Pins.PROXY_HOST, NetworkConfig.Pins.PROXY_INTERMEDIATE)
            .add(NetworkConfig.Pins.PROXY_HOST, NetworkConfig.Pins.PROXY_LEAF)
            .build()
    }


    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        certificatePinner: CertificatePinner
    ): OkHttpClient =
        OkHttpClient.Builder()
            .certificatePinner(certificatePinner)
            // Interceptores (orden importa: auth primero, logging después)
            .addInterceptor(authInterceptor)
            .addInterceptor(HttpLoggingInterceptor().apply {
                redactHeader(NetworkConfig.HEADER_AUTHORIZATION)
                level = if (NetworkConfig.isLoggingEnabled)
                    HttpLoggingInterceptor.Level.BODY
                else
                    HttpLoggingInterceptor.Level.NONE
            })
            // Timeouts
            .connectTimeout(NetworkConfig.CONNECT_TIMEOUT, TimeUnit.SECONDS)
            .readTimeout(NetworkConfig.READ_TIMEOUT, TimeUnit.SECONDS)
            .writeTimeout(NetworkConfig.WRITE_TIMEOUT, TimeUnit.SECONDS)
            // Retry automático en caso de falla temporal
            .retryOnConnectionFailure(true)
            .build()

    private fun provideGson() = GsonBuilder()
        .create()

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(NetworkConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(provideGson()))
            .build()

    @Provides
    @Singleton
    fun provideApolloClient(okHttpClient: OkHttpClient): ApolloClient {
        return ApolloClient.Builder()
            .serverUrl("https://moviedb-graphql-proxy.onrender.com/graphql")
            .okHttpClient(okHttpClient)
            .build()
    }
}