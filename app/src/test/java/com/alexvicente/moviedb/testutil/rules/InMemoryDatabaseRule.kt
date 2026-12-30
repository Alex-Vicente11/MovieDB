package com.alexvicente.moviedb.testutil.rules

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alexvicente.moviedb.core.data.local.AppDatabase
import org.junit.rules.ExternalResource

/**
 * AppDatabase real en memoria: cada test empieza con las tablas vacías.
 * Necesita Robolectric, que es quien da el Context y el SQLite.
 */
class InMemoryDatabaseRule : ExternalResource() {

    lateinit var db: AppDatabase
        private set

    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    override fun after() {
        db.close()
    }
}