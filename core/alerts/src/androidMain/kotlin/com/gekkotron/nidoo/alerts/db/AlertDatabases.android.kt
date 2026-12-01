package com.gekkotron.nidoo.alerts.db

import android.content.Context
import androidx.room.Room

/** Today's `alerts.db` on framework SQLite: no driver, so the file, its helper and the Robolectric tests stay as they were. */
fun alertDatabase(context: Context): AlertDatabase =
    Room.databaseBuilder(context.applicationContext, AlertDatabase::class.java, AlertDatabase.FILE).build()
