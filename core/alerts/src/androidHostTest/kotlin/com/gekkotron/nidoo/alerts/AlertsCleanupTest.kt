package com.gekkotron.nidoo.alerts

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.disk.DiskCache
import com.gekkotron.nidoo.alerts.db.AlertDao
import com.gekkotron.nidoo.alerts.db.AlertDatabase
import com.gekkotron.nidoo.alerts.db.AlertEntity
import com.gekkotron.nidoo.alerts.db.MetaEntity
import kotlinx.coroutines.flow.Flow
import com.gekkotron.nidoo.alerts.demo.DemoAlerts
import com.gekkotron.nidoo.alerts.media.AlertImageCache
import com.gekkotron.nidoo.alerts.media.Media
import com.gekkotron.nidoo.alerts.media.MediaSource
import com.gekkotron.nidoo.alerts.media.VideoCache
import com.gekkotron.nidoo.alerts.media.VideoState
import com.gekkotron.nidoo.alerts.sync.HistorySync
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class AlertsCleanupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: AlertDatabase
    private lateinit var repo: AlertRepository
    private lateinit var history: HistorySync
    private val now = Instant.parse("2026-10-07T12:00:00Z")
    private val clips = object : MediaSource {
        override suspend fun bytes(url: String, maxBytes: Long, onProgress: (Long, Long?) -> Unit) = Result.success(Media(ByteArray(2), null))
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AlertDatabase::class.java).allowMainThreadQueries().build()
        repo = AlertRepository(db.alerts()) { now }
        history = HistorySync(emptyFlow(), repo)
    }

    @After
    fun tearDown() = db.close()

    private fun newImageCache() = AlertImageCache(DiskCache.Builder().directory(tmp.newFolder().toOkioPath()).maxSizeBytes(1_000_000).build())

    @Test
    fun cleanupClearsHistoryImagesAndVideos(): Unit = runBlocking {
        DemoAlerts.all(now).forEach { repo.upsert(it) }
        val images = newImageCache().also { it.put("http://h/s.jpg", byteArrayOf(1)) }
        val videoDir = tmp.newFolder("v")
        val videos = VideoCache(videoDir.toOkioPath(), clips).also { cache -> cache.file("a", "http://h/c.mp4").first { it is VideoState.Ready } }

        AlertsCleanup(history, images, videos).run()

        assertTrue(repo.all(null).first().isEmpty())
        assertNull(images.open("http://h/s.jpg"))
        assertEquals(0, videoDir.listFiles()!!.size)
    }

    @Test
    fun aFailingStepDoesNotStopTheOthers(): Unit = runBlocking {
        // The history step fails (the store throws); the images and the clips are still cleared.
        val failingHistory = HistorySync(emptyFlow(), AlertRepository(FailingDao))
        val images = newImageCache().also { it.put("http://h/s.jpg", byteArrayOf(1)) }
        val videoDir = tmp.newFolder("v")
        val videos = VideoCache(videoDir.toOkioPath(), clips).also { cache -> cache.file("a", "http://h/c.mp4").first { it is VideoState.Ready } }

        AlertsCleanup(failingHistory, images, videos).run()

        assertNull(images.open("http://h/s.jpg"))
        assertEquals(0, videoDir.listFiles()!!.size)
    }

    @Test
    fun aFailingClipCacheDoesNotStopTheRest(): Unit = runBlocking {
        DemoAlerts.all(now).forEach { repo.upsert(it) }
        val images = newImageCache().also { it.put("http://h/s.jpg", byteArrayOf(1)) }
        // A regular file where the clip directory should be.
        val videos = VideoCache(tmp.newFile("not-a-dir").toOkioPath(), clips)

        AlertsCleanup(history, images, videos).run()

        assertTrue(repo.all(null).first().isEmpty())
        assertNull(images.open("http://h/s.jpg"))
    }

    private object FailingDao : AlertDao() {
        override suspend fun receivedAtOf(id: String): Long? = error("store down")
        override suspend fun insert(entity: AlertEntity) = error("store down")
        override suspend fun markResolved(id: String) = error("store down")
        override suspend fun trim(keep: Int) = error("store down")
        override fun recent(channels: List<String>, limit: Int): Flow<List<AlertEntity>> = error("store down")
        override fun all(channel: String?): Flow<List<AlertEntity>> = error("store down")
        override fun byId(id: String): Flow<AlertEntity?> = error("store down")
        override suspend fun deleteAll() = error("store down")
        override suspend fun meta(key: String): Long? = error("store down")
        override suspend fun putMeta(meta: MetaEntity) = error("store down")
        override suspend fun deleteMeta(key: String) = error("store down")
    }
}
