package com.gekkotron.nidoo.alerts.db

import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.demo.DemoAlerts
import com.gekkotron.nidoo.alerts.sync.HistorySync
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Room on the bundled driver: the DAO's transactions behave on iOS as they do on Android (plan review focus 2). */
class IosAlertDatabaseTest {
    private val t0 = Instant.fromEpochSeconds(1_800_000_000)

    private fun withDatabase(block: suspend (AlertDatabase) -> Unit) = runBlocking {
        val db = inMemoryAlertDatabase()
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    @Test
    fun upsertKeepsTheFirstReceivedAt() = withDatabase { db ->
        val repo = AlertRepository(db.alerts())
        val first = DemoAlerts.all(t0)[0]
        repo.upsert(first)
        repo.upsert(first.copy(title = "Updated", receivedAt = t0 + 1.hours))
        val stored = assertNotNull(repo.byId(first.id).first())
        assertEquals("Updated", stored.title)
        assertEquals(first.receivedAt, stored.receivedAt)
    }

    @Test
    fun trimKeepsTheNewest200() = withDatabase { db ->
        val repo = AlertRepository(db.alerts())
        val template = DemoAlerts.all(t0)[0]
        for (i in 1..201) {
            val sent = Instant.fromEpochSeconds(i.toLong())
            repo.upsert(template.copy(id = "a$i", sentAt = sent, receivedAt = sent))
        }
        val ids = repo.all(null).first().map { it.id }
        assertEquals(200, ids.size)
        assertFalse("a1" in ids)
    }

    @Test
    fun clearAllBlocksOlderHistory() = withDatabase { db ->
        val t1 = t0 + 1.hours
        val repo = AlertRepository(db.alerts()) { t1 }
        repo.clearAll()
        val template = DemoAlerts.all(t0)[0]
        val before = t1 - 1.seconds
        assertFalse(repo.insertIfMissing(template.copy(id = "old", sentAt = before, receivedAt = before)))
        assertTrue(repo.all(null).first().isEmpty())
        val after = t1 + 1.seconds
        assertTrue(repo.insertIfMissing(template.copy(id = "new", sentAt = after, receivedAt = after)))
    }

    @Test
    fun recentFiltersByChannel() = withDatabase { db ->
        val repo = AlertRepository(db.alerts())
        DemoAlerts.all(t0).forEach { repo.upsert(it) }
        assertEquals(
            listOf("demo-security", "demo-camera"),
            repo.recent(setOf(AlertChannel.SECURITY, AlertChannel.CAMERA), 5).first().map { it.id },
        )
    }

    @Test
    fun retainedHistoryIsStoredOnIos() = withDatabase { db ->
        val repo = AlertRepository(db.alerts())
        val sync = HistorySync(emptyFlow(), repo)
        val history = """[
            {"v":1,"id":"h1","channel":"camera","severity":"info","title":"One","body":"","silent":false,"sent_at":1790000000},
            {"v":1,"id":"h2","channel":"camera","severity":"info","title":"Two","body":"","silent":false,"sent_at":1790000001}
        ]"""
        assertEquals(2, sync.handle(history, retained = true))
        assertEquals(setOf("h1", "h2"), repo.all(null).first().map { it.id }.toSet())
        assertEquals(2, sync.catchUp.value)
        assertEquals(0, sync.handle(history, retained = true))
    }

    @Test
    fun fileDatabaseSurvivesReopen() = runBlocking<Unit> {
        val dir = (NSTemporaryDirectory().toPath() / "nidoo-alerts-${NSUUID().UUIDString}")
        FileSystem.SYSTEM.createDirectories(dir)
        try {
            val path = dir / AlertDatabase.FILE
            val alert = DemoAlerts.all(t0)[0]
            val first = alertDatabase(path)
            try {
                AlertRepository(first.alerts()).upsert(alert)
            } finally {
                first.close()
            }
            val reopened = alertDatabase(path)
            try {
                assertNotNull(AlertRepository(reopened.alerts()).byId(alert.id).first())
            } finally {
                reopened.close()
            }
        } finally {
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }
}
