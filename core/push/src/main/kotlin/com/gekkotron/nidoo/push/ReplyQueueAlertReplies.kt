package com.gekkotron.nidoo.push

import com.gekkotron.nidoo.alerts.reply.AlertReplies
import com.gekkotron.nidoo.alerts.reply.ReplyOutcome
import kotlinx.coroutines.flow.first

/** Android answers through WorkManager: enqueue, then wait for the worker to settle. */
class ReplyQueueAlertReplies(private val queue: ReplyQueue) : AlertReplies {
    override suspend fun send(alertId: String, actionId: String, label: String): ReplyOutcome {
        val id = queue.enqueue(alertId, actionId, label)
        return when (queue.state(id).first { it != ReplyState.PENDING }) {
            ReplyState.SENT -> ReplyOutcome.SENT
            else -> ReplyOutcome.FAILED
        }
    }
}
