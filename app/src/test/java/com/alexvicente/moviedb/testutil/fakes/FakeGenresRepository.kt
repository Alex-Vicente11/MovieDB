package com.alexvicente.moviedb.testutil.fakes

import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Genre
import com.alexvicente.moviedb.features.genres.domain.repository.GenresRepository

/**
 * `result` es la respuesta por defecto. Con `enqueue(...)` se programa una secuencia
 * (p. ej. Error y luego Success para probar el reintento); cuando la cola se vacía
 * vuelve a `result`.
 *
 * `beforeReturn` se ejecuta antes de devolver: un test puede suspenderlo con un
 * CompletableDeferred para simular una carga lenta y comprobar la cancelación.
 */
class FakeGenresRepository : GenresRepository {

    var result: Resource<List<Genre>> = Resource.Success(emptyList())

    var beforeReturn: suspend () -> Unit = {}

    var callCount: Int = 0
        private set

    private val queuedResults = ArrayDeque<Resource<List<Genre>>>()

    fun enqueue(vararg results: Resource<List<Genre>>) {
        queuedResults.addAll(results)
    }

    override suspend fun getGenres(): Resource<List<Genre>> {
        callCount++
        beforeReturn()
        return queuedResults.removeFirstOrNull() ?: result
    }
}