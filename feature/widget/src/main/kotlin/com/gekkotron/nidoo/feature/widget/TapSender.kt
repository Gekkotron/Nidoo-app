package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.work.WidgetScheduler
import kotlin.time.TimeSource

/**
 * A tap sent from the tap itself, without waiting for a background job to be scheduled (widget connections spec
 * 2026-12-02 §2). The job only takes over when nothing went out, so a command is never sent twice.
 *
 * Durable: before the try, a backup of the command is stored as a delayed job ([WidgetScheduler.arm]). If Android kills
 * the process before the publish, that job sends it. The try drops the backup just before the publish, the point of no
 * return, so the backup and the try never both send it.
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
        // Stored on disk before anything can go out: the process may die at any point of the try.
        val backup = scheduler.arm(id, command)
        var dropped = false
        val drop: suspend () -> Unit = {
            if (!dropped) {
                scheduler.disarm(backup)
                dropped = true
            }
        }
        val outcome = refresher.send(id, command, code = null, limits = limits, beforePublish = drop)
        when (outcome) {
            // Settled, or failed in a way the job would repeat (a refused login, an entity the house does not list).
            SendOutcome.DONE -> drop()
            // Nothing went out (no network in time, slow connection): the backup runs now, waits for the network and sends it.
            SendOutcome.NOT_SENT -> scheduler.fire(backup, id, command)
            // It went out but the answer did not come in time: a refresh settles the tile, the command is not repeated.
            SendOutcome.UNSETTLED -> {
                drop()
                scheduler.refreshNow()
            }
        }
        log("widget tap $id: $outcome in ${started.elapsedNow().inWholeMilliseconds}ms")
    }
}
