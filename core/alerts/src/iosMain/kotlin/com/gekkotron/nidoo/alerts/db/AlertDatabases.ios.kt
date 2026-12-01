package com.gekkotron.nidoo.alerts.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.Path

/** The iOS history at [path] (`nidooCachePath(AlertDatabase.FILE)`), on the SQLite bundled with the app. */
fun alertDatabase(path: Path): AlertDatabase =
    Room.databaseBuilder<AlertDatabase>(name = path.toString())
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

/** A throwaway database on the same driver, for tests. */
internal fun inMemoryAlertDatabase(): AlertDatabase =
    Room.inMemoryDatabaseBuilder<AlertDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
