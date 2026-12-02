package com.gekkotron.nidoo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.disk.DiskCache
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.db.AlertDatabase
import com.gekkotron.nidoo.alerts.media.AlertImageCache
import com.gekkotron.nidoo.alerts.media.MediaSource
import com.gekkotron.nidoo.alerts.media.Media
import com.gekkotron.nidoo.alerts.media.VideoCache
import com.gekkotron.nidoo.alerts.sync.HistorySync
import kotlinx.coroutines.flow.emptyFlow
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.robolectric.RuntimeEnvironment
import com.gekkotron.nidoo.alerts.AlertsCleanup
import com.gekkotron.nidoo.push.FcmTokens
import com.gekkotron.nidoo.push.PushRegistrar
import com.gekkotron.nidoo.push.PushTarget
import com.gekkotron.nidoo.push.PushTargets
import com.gekkotron.nidoo.push.RegistrationQueue
import com.gekkotron.nidoo.push.RegistrationStore
import com.gekkotron.nidoo.push.ReplyQueue
import com.gekkotron.nidoo.push.ReplyState
import com.gekkotron.nidoo.push.TopicPublisher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SetUpAgainCleanupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val events = mutableListOf<String>()

    private val targets = object : PushTargets {
        override suspend fun current(): PushTarget = PushTarget.Ready("install-1", "nidoo/push/tokens/install-1")
        override val changes: Flow<PushTarget> get() = flowOf(PushTarget.Ready("install-1", "nidoo/push/tokens/install-1"))
    }
    private val tokens = object : FcmTokens {
        override suspend fun token() = "token-1"
        override suspend fun delete() {
            events += "deleteToken"
        }
    }
    private val queue = object : RegistrationQueue {
        override fun enqueue() = Unit
        override fun cancel() {
            events += "cancelRegister"
        }

        override val active: Flow<Boolean> get() = flowOf(false)
    }
    private val replies = object : ReplyQueue {
        override fun enqueue(alertId: String, actionId: String, label: String): UUID = UUID.randomUUID()
        override fun state(id: UUID): Flow<ReplyState> = flowOf(ReplyState.PENDING)
        override fun cancelAll() {
            events += "cancelReplies"
        }
    }
    private lateinit var db: AlertDatabase
    private lateinit var alerts: AlertsCleanup

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AlertDatabase::class.java).allowMainThreadQueries().build()
        val source = object : MediaSource {
            override suspend fun bytes(url: String, maxBytes: Long, onProgress: (Long, Long?) -> Unit) = Result.success(Media(ByteArray(2), null))
        }
        // The real collaborators, over empty stores: the test only watches when and how often the cleanup runs.
        alerts = object : AlertsCleanup(
            HistorySync(emptyFlow(), AlertRepository(db.alerts())),
            AlertImageCache(DiskCache.Builder().directory(tmp.newFolder().toOkioPath()).maxSizeBytes(1_000_000).build()),
            VideoCache(tmp.newFolder().toOkioPath(), source),
        ) {
            override suspend fun run() {
                events += "alertsCleanup"
            }
        }
    }

    @After
    fun tearDown() = db.close()

    private fun newRegistrar(tokens: FcmTokens, publisher: TopicPublisher): PushRegistrar {
        val store = RegistrationStore.create(tmp.newFile().also { it.delete() }, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        return PushRegistrar(targets, tokens, publisher, store, queue, { PushRegistrar.DeviceInfo("p", "en") })
    }

    private fun cleanup(publisher: TopicPublisher) =
        SetUpAgainCleanup(newRegistrar(tokens, publisher), replies, alerts) { events += "dismissNotifications" }

    @Test
    fun `it unregisters, cancels the replies, dismisses the notifications and runs the alerts cleanup once`(): Unit = runBlocking {
        val sent = mutableListOf<Triple<String, String, Boolean>>()
        cleanup({ topic, payload, retain -> sent += Triple(topic, payload.decodeToString(), retain); Result.success(Unit) }).run()

        assertEquals(listOf(Triple("nidoo/push/tokens/install-1", "", true)), sent)
        assertTrue("cancelReplies" in events && "dismissNotifications" in events && "deleteToken" in events)
        assertEquals(1, events.count { it == "alertsCleanup" })
    }

    @Test
    fun `the unregister happens first, while the profile is still there to read`(): Unit = runBlocking {
        cleanup({ _, _, _ -> events += "publish"; Result.success(Unit) }).run()
        assertTrue(events.indexOf("cancelRegister") < events.indexOf("publish"))
        assertTrue(events.indexOf("publish") < events.indexOf("dismissNotifications"))
        assertTrue(events.indexOf("publish") < events.indexOf("alertsCleanup"))
    }

    @Test
    fun `a failing step never stops the next ones`(): Unit = runBlocking {
        val throwing = object : FcmTokens {
            override suspend fun token(): String = throw IOException("no")
            override suspend fun delete(): Unit = throw IOException("no")
        }
        val registrar = newRegistrar(throwing, TopicPublisher { _, _, _ -> throw IOException("broker down") })
        SetUpAgainCleanup(registrar, replies, alerts) { throw IllegalStateException("no notification service") }.run()
        assertTrue("alertsCleanup" in events)
        assertTrue("cancelReplies" in events)
    }

    @Test
    fun `the widgets are reset last, even after a failing step`(): Unit = runBlocking {
        val registrar = newRegistrar(tokens, TopicPublisher { _, _, _ -> Result.success(Unit) })
        SetUpAgainCleanup(registrar, replies, alerts, resetWidgets = { events += "resetWidgets" }) {
            throw IllegalStateException("no notification service")
        }.run()
        assertEquals("resetWidgets", events.last())
    }
}
