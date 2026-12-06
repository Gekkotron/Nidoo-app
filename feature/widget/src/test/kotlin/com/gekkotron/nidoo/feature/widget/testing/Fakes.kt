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

/** A [WidgetEntities] with canned results. */
class FakeWidgetEntities(
    var refresh: RefreshResult = RefreshResult.Failed(Failure.OFFLINE),
    var catalog: CatalogResult = CatalogResult.Failed(Failure.OFFLINE),
    var send: suspend () -> SendResult = { SendResult.NotConfirmed },
) : WidgetEntities {
    val limitsSeen = mutableListOf<SendLimits?>()
    val idsSent = mutableListOf<String>()
    override suspend fun refresh(ids: Set<String>) = refresh
    override suspend fun send(id: String, command: Command, limits: SendLimits?): SendResult {
        limitsSeen += limits
        idsSent += id
        return send()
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
    override fun ensurePeriodic() { periodic++ }
    override fun cancelPeriodic() { cancelled++ }
    override fun refreshNow() { now++ }
    override suspend fun send(id: String, command: WidgetCommand, code: String?) {
        sent += Triple(id, command, code)
        queued += id
    }
    override suspend fun hasQueuedSend(id: String): Boolean = id in queued
}
