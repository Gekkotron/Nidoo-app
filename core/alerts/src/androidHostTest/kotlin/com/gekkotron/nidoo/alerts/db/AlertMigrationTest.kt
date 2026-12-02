package com.gekkotron.nidoo.alerts.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class AlertMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AlertDatabase::class.java)

    @Test
    fun `migration 1 to 2 keeps rows and adds a null loc`() {
        helper.createDatabase("migrate.db", 1).use { db ->
            db.execSQL(
                "INSERT INTO alerts (id, channel, severity, title, body, imageUrl, videoUrl, entityId, actionsJson, source, silent, resolved, sentAt, receivedAt) " +
                    "VALUES ('a1', 'camera', 'info', 'Driveway', 'Car in Driveway', NULL, NULL, NULL, '[]', 'frigate', 0, 0, 1000, 1000)",
            )
        }
        helper.runMigrationsAndValidate("migrate.db", 2, true).use { db ->
            db.query("SELECT body, locJson FROM alerts WHERE id = 'a1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Car in Driveway", c.getString(0))
                assertNull(c.getString(1))
            }
        }
    }

    /** A v2 file written by today's app opens with the common database: same identity hash, every row, the clear marker. */
    @Test
    fun migratedFileOpensWithTheCommonDatabase() = runBlocking {
        helper.createDatabase("upgrade.db", 1).use { db ->
            db.execSQL(
                "INSERT INTO alerts (id, channel, severity, title, body, imageUrl, videoUrl, entityId, actionsJson, source, silent, resolved, sentAt, receivedAt) " +
                    "VALUES ('a1', 'camera', 'info', 'Driveway', 'Car', NULL, NULL, NULL, '[]', 'frigate', 0, 0, 1000, 2000)",
            )
            db.execSQL("INSERT INTO alert_meta (`key`, value) VALUES ('clearedAt', 500)")
        }
        helper.runMigrationsAndValidate("upgrade.db", 2, true).close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, AlertDatabase::class.java, "upgrade.db").build()
        try {
            val alert = room.alerts().byId("a1").first()!!.toAlert()
            assertEquals(2000L, alert.receivedAt.toEpochMilliseconds())
            assertEquals(500L, room.alerts().meta(AlertDao.CLEARED_AT))
        } finally {
            room.close()
        }
    }
}
