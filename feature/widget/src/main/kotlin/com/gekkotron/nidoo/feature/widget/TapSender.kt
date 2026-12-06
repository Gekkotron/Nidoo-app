package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.work.WidgetScheduler
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.TimeSource

/**
 * A tap sent from the tap itself, without waiting for a background job to be scheduled (widget connections spec
 * 2026-12-02 §2). The job only takes over when nothing went out, so a command is never sent twice.
 *
 * Two taps on one tile reach the house in tap order. A tap never overtakes the job of an earlier one: while a command for
 * its tile is queued, or an earlier tap of its tile is still being sent, it is queued behind it instead of sent directly.
 */
class TapSender(
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetScheduler,
    private val limits: SendLimits = SendLimits.TAP,
    /** One line per tap, for reading the lag off a phone's log. */
    private val log: (String) -> Unit = {},
) {
    /** One per tile: a tap holds it from the first redraw until its command is sent or queued. */
    private val lanes = ConcurrentHashMap<String, Mutex>()

    suspend fun tap(id: String, command: WidgetCommand) {
        val started = TimeSource.Monotonic.markNow()
        val lane = lanes.getOrPut(id) { Mutex() }
        // An earlier tap of this tile is still being sent: wait for it, so its fallback, if any, is queued first.
        val waited = !lane.tryLock()
        if (waited) lane.lock()
        try {
            // Before anything else, so the tap is visibly taken.
            refresher.markPending(id)
            // Queued, never tried directly: sending now would overtake the queued command. A tap that waited also goes
            // to the job, since the earlier tap used up the time its broadcast has.
            if (waited || scheduler.hasQueuedSend(id)) {
                scheduler.send(id, command, code = null)
                log("widget tap $id: QUEUED in ${started.elapsedNow().inWholeMilliseconds}ms")
                return
            }
            send(id, command, started)
        } finally {
            lane.unlock()
        }
    }

    private suspend fun send(id: String, command: WidgetCommand, started: TimeSource.Monotonic.ValueTimeMark) {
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
