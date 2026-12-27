package com.alexvicente.moviedb.core.data.util

import android.util.Log
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException

class SaveToCacheTest {

    // Solo WARN: en release, ReleaseTree descarta los niveles inferiores.
    private val loggedExceptions = mutableListOf<Throwable?>()
    private val warningsTree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority == Log.WARN) loggedExceptions += t
        }
    }

    @Before
    fun setUp() {
        Timber.plant(warningsTree)
    }

    @After
    fun tearDown() {
        Timber.uproot(warningsTree)
    }

    @Test
    fun whenSavingSucceeds_savesOnceAndLogsNothing() = runTest {
        var saves = 0

        saveToCache { saves++ }

        assertThat(saves).isEqualTo(1)
        assertThat(loggedExceptions).isEmpty()
    }

    // Sin la excepción en el log, ReleaseTree solo dejaría un breadcrumb y el fallo no llegaría al panel.
    @Test
    fun whenSavingFails_logsTheExceptionAndDoesNotThrow() = runTest {
        val diskFull = IllegalStateException("disk full")

        saveToCache { throw diskFull }

        assertThat(loggedExceptions).isEqualTo(listOf(diskFull))
    }

    @Test
    fun whenSavingIsCancelled_rethrowsTheCancellationAndLogsNothing() = runTest {
        val outcome = runCatching { saveToCache { throw CancellationException("cancelled") } }

        assertThat(outcome.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        assertThat(loggedExceptions).isEmpty()
    }
}