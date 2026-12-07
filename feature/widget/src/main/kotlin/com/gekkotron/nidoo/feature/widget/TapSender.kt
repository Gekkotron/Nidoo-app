package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.work.WidgetScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * A tap sent from the tap itself, without waiting for a background job to be scheduled (widget connections spec
 * 2026-12-02 §2). The job only takes over when nothing went out, so a command is never sent twice.
 *
 * It runs inside the tap's broadcast, so it ends within [BOUND]: one cut-short redraw before the send, the send
 * (a hard bound of [SendLimits.total]), and one cut-short redraw after it. The scheduler's short writes are not counted.
 *
 * Two taps on one tile reach the house in tap order. A tap never overtakes the job of an earlier one: while a command for
 * its tile is queued, or an earlier tap of its tile is still being sent, it is queued behind it instead of sent directly.
 *
 * Durable: before the try, a backup of the command is stored as a delayed job ([WidgetScheduler.arm]). If Android kills
 * the process before the publish, that job sends it. The try drops the backup just before the publish, the point of no
 * return, so the backup and the try never both send it. The backup sits in its tile's queue, so a tap made after the
 * process died queues behind it.
 */
class TapSender(
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetScheduler,
    private val limits: SendLimits = SendLimits.TAP,
    private val redraw: Duration = REDRAW,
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
            // Before anything else, so the tap is visibly taken. A slow redraw is cut: sending matters more than showing "…".
            withTimeoutOrNull(redraw) { refresher.markPending(id) }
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
        // Stored on disk before anything can go out: the process may die at any point of the try.
        val backup = scheduler.arm(id, command)
        var dropped = false
        val drop: suspend () -> Unit = {
            if (!dropped) {
                scheduler.disarm(backup)
                dropped = true
            }
        }
        val result = refresher.ask(id, command, code = null, limits = limits, beforePublish = drop)
        // The command's fate is handed off before any redraw, so cutting the redraw below can never lose the command.
        val outcome = result.outcome()
        when (outcome) {
            // Settled, or failed in a way the job would repeat (a refused login, an entity the house does not list).
            SendOutcome.DONE -> drop()
            // Nothing went out (no network in time, slow connection): the backup runs now, waits for the network and sends it.
            SendOutcome.NOT_SENT -> scheduler.fire(id, command)
            // It went out but the answer did not come in time: a refresh settles the tile, the command is not repeated.
            SendOutcome.UNSETTLED -> {
                drop()
                scheduler.refreshNow()
            }
        }
        // A cut redraw leaves the tile showing "…": a refresh redraws it.
        if (outcome == SendOutcome.DONE && withTimeoutOrNull(redraw) { refresher.settle(id, result) } == null) scheduler.refreshNow()
        log("widget tap $id: $outcome in ${started.elapsedNow().inWholeMilliseconds}ms")
    }

    companion object {
        /**
         * Android's rule for a broadcast receiver, `goAsync()` included: done within 10 s, else an ANR. Glance's action
         * broadcast carries no FLAG_RECEIVER_FOREGROUND, so AOSP actually allows it 60 s; the documented 10 s is the safe bound.
         */
        val BROADCAST_LIMIT = 10.seconds

        /** Left inside [BROADCAST_LIMIT] for what runs before the tap: a cold process start and Glance's dispatch. */
        val COLD_START = 2.seconds

        /** The most one redraw (a snapshot write and a Glance update) may take inside a tap. */
        val REDRAW = 1.seconds

        /** The longest a tap with the default limits can take. */
        val BOUND = REDRAW * 2 + SendLimits.TAP.total
    }
}
