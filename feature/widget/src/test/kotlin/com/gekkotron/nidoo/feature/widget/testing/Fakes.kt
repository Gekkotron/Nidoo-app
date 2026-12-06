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
    override suspend fun refresh(ids: Set<String>) = refresh
    override suspend fun send(id: String, command: Command, limits: SendLimits?, beforePublish: suspend () -> Unit): SendResult {
        limitsSeen += limits
        return send(beforePublish)
    }
    override suspend fun catalog() = catalog
}

/** Records what a [WidgetScheduler] was asked to do. */
class FakeScheduler : WidgetScheduler {
    var periodic = 0
    var cancelled = 0
    var now = 0
    val sent = mutableListOf<Triple<String, WidgetCommand, String?>>()
    val armed = mutableListOf<Triple<String, String, WidgetCommand>>()
    val disarmed = mutableListOf<String>()
    val fired = mutableListOf<Triple<String, String, WidgetCommand>>()
    override fun ensurePeriodic() { periodic++ }
    override fun cancelPeriodic() { cancelled++ }
    override fun refreshNow() { now++ }
    override fun send(id: String, command: WidgetCommand, code: String?) { sent += Triple(id, command, code) }
    override suspend fun arm(id: String, command: WidgetCommand): String = "backup-${armed.size}".also { armed += Triple(it, id, command) }
    override suspend fun disarm(key: String) { disarmed += key }
    override fun fire(key: String, id: String, command: WidgetCommand) { fired += Triple(key, id, command) }
}
