package com.gekkotron.nidoo.alerts.reply

import com.gekkotron.nidoo.alerts.PushTopics
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DirectAlertRepliesTest {
    private val direct = ProfileState.Ready(ConnectionProfile.Direct(LocalBroker("192.168.1.91")))

    private class Recorder(var behaviour: suspend (Int) -> Unit = {}) {
        val sent = mutableListOf<Pair<String, String>>()
        suspend fun publish(topic: String, payload: ByteArray) {
            sent += topic to payload.decodeToString()
            behaviour(sent.size)
        }
    }

    private fun TestScope.replies(rec: Recorder, state: ProfileState = direct) = DirectAlertReplies(
        publish = rec::publish,
        states = MutableStateFlow(state),
        installId = { "i1" },
        scope = backgroundScope,
        clock = { Instant.fromEpochSeconds(1_700_000_000) },
    )

    @Test
    fun publishesTheReplyPayload() = runTest {
        val rec = Recorder()
        assertEquals(ReplyOutcome.SENT, replies(rec).send("a1", "open", "Open"))
        assertEquals(listOf(PushTopics.RESPONSES to """{"id":"a1","action":"open","install_id":"i1","ts":1700000000}"""), rec.sent)
    }

    @Test
    fun demoSucceedsWithoutPublishing() = runTest {
        val rec = Recorder()
        assertEquals(ReplyOutcome.SENT, replies(rec, ProfileState.Ready(ConnectionProfile.Demo)).send("a1", "open", "Open"))
        assertEquals(0, rec.sent.size)
    }

    @Test
    fun noProfileFails() = runTest {
        val rec = Recorder()
        assertEquals(ReplyOutcome.FAILED, replies(rec, ProfileState.None).send("a1", "open", "Open"))
        assertEquals(0, rec.sent.size)
    }

    @Test
    fun retriesThenSucceeds() = runTest {
        val rec = Recorder { n -> if (n < 3) error("offline") }
        assertEquals(ReplyOutcome.SENT, replies(rec).send("a1", "open", "Open"))
        assertEquals(3, rec.sent.size)
        assertEquals(1, rec.sent.toSet().size)
    }

    @Test
    fun givesUpAfterThreeAttempts() = runTest {
        val rec = Recorder { error("offline") }
        assertEquals(ReplyOutcome.FAILED, replies(rec).send("a1", "open", "Open"))
        assertEquals(3, rec.sent.size)
    }

    @Test
    fun aHungPublishCountsAsAFailedAttempt() = runTest {
        val rec = Recorder { awaitCancellation() }
        assertEquals(ReplyOutcome.FAILED, replies(rec).send("a1", "open", "Open"))
        assertEquals(3, rec.sent.size)
        assertTrue(currentTime >= 36_000, "took $currentTime ms")
    }

    @Test
    fun aDoubleTapPublishesOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val rec = Recorder { gate.await() }
        val r = replies(rec)
        val first = async { r.send("a1", "open", "Open") }
        val second = async { r.send("a1", "open", "Open") }
        testScheduler.runCurrent()
        gate.complete(Unit)
        assertEquals(ReplyOutcome.SENT, first.await())
        assertEquals(ReplyOutcome.SENT, second.await())
        assertEquals(1, rec.sent.size)
    }
}
