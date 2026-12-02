package com.gekkotron.nidoo.alerts.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

/**
 * Version 2 adds `alerts.locJson`; schemas exported to `core/alerts/schemas` (spec §6.1, localized alerts §5.1).
 * Built by `alertDatabase(context)` on Android (framework SQLite) and `alertDatabase(path)` on iOS (bundled driver).
 */
@Database(
    entities = [AlertEntity::class, MetaEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@ConstructedBy(AlertDatabaseConstructor::class)
abstract class AlertDatabase : RoomDatabase() {
    abstract fun alerts(): AlertDao

    companion object {
        const val FILE = "alerts.db"
    }
}

/** Room generates the `actual` for each platform (KSP). */
@Suppress("KotlinNoActualForExpect")
expect object AlertDatabaseConstructor : RoomDatabaseConstructor<AlertDatabase> {
    override fun initialize(): AlertDatabase
}
