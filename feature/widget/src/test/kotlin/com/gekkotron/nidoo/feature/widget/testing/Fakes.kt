package com.gekkotron.nidoo.feature.widget.testing

import com.gekkotron.nidoo.feature.widget.CatalogResult
import com.gekkotron.nidoo.feature.widget.Failure
import com.gekkotron.nidoo.feature.widget.RefreshResult
import com.gekkotron.nidoo.feature.widget.SendLimits
import com.gekkotron.nidoo.feature.widget.SendResult
import com.gekkotron.nidoo.feature.widget.WidgetEntities
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.work.WidgetScheduler
import com.gekkotron.nidoo.model.Command

/** A [WidgetEntities] with canned results. [send] is handed the hook to call where a real send would publish. */
class FakeWidgetEntities(
    var refresh: RefreshResult = RefreshResult.Failed(Failure.OFFLINE),
    var catalog: CatalogResult = CatalogResult.Failed(Failure.OFFLINE),
    var send: suspend (publish: suspend () -> Unit) -> SendResult = { SendResult.NotConfirmed },
) : WidgetEntities {
    val limitsSeen = mutableListOf<SendLimits?>()
    val idsSent = mutableListOf<String>()
    override suspend fun refresh(ids: Set<String>) = refresh
    override suspend fun send(id: String, command: Command, limits: SendLimits?, beforePublish: suspend () -> Unit): SendResult {
        limitsSeen += limits
        idsSent += id
        return send(beforePublish)
    }
    override suspend fun catalog() = catalog
}

/** Records what a [WidgetScheduler] was asked to do. A sent command stays [queued] until a test clears it. */
class FakeScheduler : WidgetScheduler {
    var periodic = 0
    var cancelled = 0
    var now = 0
    val sent = mutableListOf<Triple<String, WidgetCommand, String?>>()
    val queued = mutableSetOf<String>()
    val armed = mutableListOf<Triple<String, String, WidgetCommand>>()
    val disarmed = mutableListOf<String>()
    val fired = mutableListOf<Pair<String, WidgetCommand>>()

    /** Every command handed to the job, by [send] or [fire], in the order it was queued. */
    val jobs = mutableListOf<Pair<String, WidgetCommand>>()
    override fun ensurePeriodic() { periodic++ }
    override fun cancelPeriodic() { cancelled++ }
    override fun refreshNow() { now++ }
    override suspend fun send(id: String, command: WidgetCommand, code: String?) {
        sent += Triple(id, command, code)
        jobs += id to command
        queued += id
    }
    override suspend fun hasQueuedSend(id: String): Boolean = id in queued

    /** As the real one: a stored backup is a queued send of its tile until it is disarmed. */
    override suspend fun arm(id: String, command: WidgetCommand): String = "backup-${armed.size}".also {
        armed += Triple(it, id, command)
        queued += id
    }
    override suspend fun disarm(key: String) {
        disarmed += key
        armed.firstOrNull { it.first == key }?.let { queued -= it.second }
    }
    override suspend fun fire(id: String, command: WidgetCommand) {
        fired += id to command
        jobs += id to command
        queued += id
    }
}
