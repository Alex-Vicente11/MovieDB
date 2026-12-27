package com.alexvicente.moviedb.core.data.util

import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException

/**
 * Guarda en la caché una respuesta que ya llegó. Si falla, lo registra y sigue: no poder guardar
 * no debe hacer que el usuario pierda también la respuesta.
 *
 * La excepción va en el log para que ReleaseTree la envíe a Crashlytics; en pantalla no se nota el fallo.
 * Relanza CancellationException, igual que [safeApiCall].
 */
suspend fun saveToCache(save: suspend () -> Unit) {
    try {
        save()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "No se pudo guardar la respuesta en la caché")
    }
}