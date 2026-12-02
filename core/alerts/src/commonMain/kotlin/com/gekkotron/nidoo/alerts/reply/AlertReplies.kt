package com.gekkotron.nidoo.alerts.reply

enum class ReplyOutcome { SENT, FAILED }

/** Answers an alert's action button ("Open the gate", ...) to the hub. Android queues it; iOS publishes it live. */
fun interface AlertReplies {
    suspend fun send(alertId: String, actionId: String, label: String): ReplyOutcome
}
