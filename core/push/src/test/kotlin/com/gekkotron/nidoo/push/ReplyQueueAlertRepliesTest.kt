package com.gekkotron.nidoo.push

import com.gekkotron.nidoo.alerts.reply.ReplyOutcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals

class ReplyQueueAlertRepliesTest {
    private class FakeQueue(private val final: ReplyState) : ReplyQueue {
        val enqueued = mutableListOf<Triple<String, String, String>>()
        private val id = UUID.randomUUID()
        override fun enqueue(alertId: String, actionId: String, label: String): UUID {
            enqueued += Triple(alertId, actionId, label)
            return id
        }
        override fun state(id: UUID): Flow<ReplyState> = flowOf(ReplyState.PENDING, final)
        override fun cancelAll() = Unit
    }

    @Test
    fun sentWhenTheQueueSucceeds() = runBlocking {
        val q = FakeQueue(ReplyState.SENT)
        assertEquals(ReplyOutcome.SENT, ReplyQueueAlertReplies(q).send("a1", "open", "Open"))
        assertEquals(listOf(Triple("a1", "open", "Open")), q.enqueued)
    }

    @Test
    fun failedWhenTheQueueFails() = runBlocking {
        assertEquals(ReplyOutcome.FAILED, ReplyQueueAlertReplies(FakeQueue(ReplyState.FAILED)).send("a1", "open", "Open"))
    }
}
