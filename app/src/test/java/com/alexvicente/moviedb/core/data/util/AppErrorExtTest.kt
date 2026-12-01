package com.alexvicente.moviedb.core.data.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppErrorExtTest {

    // Recorre los 8 tipos: antes RateLimited y Database nunca pasaban por toUserMessage() en ningún test.
    @Test
    fun whenAnyErrorType_toUserMessageReturnsItsOwnMessage() {
        val errors = listOf(
            AppError.Network("red"),
            AppError.Server(500, "servidor"),
            AppError.Unauthorized("auth"),
            AppError.NotFound("no existe"),
            AppError.RateLimited("limite"),
            AppError.Database("base de datos"),
            AppError.GraphQL("graphql"),
            AppError.Unknown("desconocido")
        )

        val messages = errors.map { it.toUserMessage() }

        assertThat(messages).containsExactly(
            "red", "servidor", "auth", "no existe", "limite", "base de datos", "graphql", "desconocido"
        ).inOrder()
    }
}