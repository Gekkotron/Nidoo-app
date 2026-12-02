package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.work.WidgetScheduler
import kotlin.time.TimeSource

/**
 * A tap sent from the tap itself, without waiting for a background job to be scheduled (widget connections spec
 * 2026-12-02 §2). The job only takes over when nothing went out, so a command is never sent twice.
 */
class TapSender(
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetScheduler,
    private val limits: SendLimits = SendLimits.TAP,
    /** One line per tap, for reading the lag off a phone's log. */
    private val log: (String) -> Unit = {},
) {
    suspend fun tap(id: String, command: WidgetCommand) {
        val started = TimeSource.Monotonic.markNow()
        // Before anything else, so the tap is visibly taken.
        refresher.markPending(id)
        val outcome = refresher.send(id, command, code = null, limits = limits)
        when (outcome) {
            SendOutcome.DONE -> Unit
            // Nothing went out (no network in time, slow connection): the job waits for the network and sends it.
            SendOutcome.NOT_SENT -> scheduler.send(id, command, code = null)
            // It went out but the answer did not come in time: a refresh settles the tile, the command is not repeated.
            SendOutcome.UNSETTLED -> scheduler.refreshNow()
        }
        log("widget tap $id: $outcome in ${started.elapsedNow().inWholeMilliseconds}ms")
    }
}
