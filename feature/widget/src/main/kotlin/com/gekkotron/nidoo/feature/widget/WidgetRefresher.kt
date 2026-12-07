package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.LinkStatus
import com.gekkotron.nidoo.feature.widget.model.TileStatus
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.model.WidgetSnapshot
import com.gekkotron.nidoo.feature.widget.store.WidgetConfigStore
import com.gekkotron.nidoo.feature.widget.store.WidgetSnapshotStore

/** Redraws every placed widget. */
fun interface WidgetUpdater {
    suspend fun updateAll()
}

/**
 * What a send left behind. [DONE]: the tile is settled, confirmed or failed. [NOT_SENT]: nothing went out and the tile is
 * still pending, so the command may be sent again. [UNSETTLED]: it went out and the tile is still pending, waiting for a refresh.
 */
enum class SendOutcome { DONE, NOT_SENT, UNSETTLED }

fun SendResult.outcome(): SendOutcome = when (this) {
    SendResult.NotSent -> SendOutcome.NOT_SENT
    SendResult.Sent -> SendOutcome.UNSETTLED
    is SendResult.Confirmed, SendResult.NotConfirmed, is SendResult.Failed -> SendOutcome.DONE
}

/** The refresh and command logic behind the workers (widgets spec §3.4); workers stay thin so this is testable without WorkManager. */
class WidgetRefresher(
    private val entities: WidgetEntities,
    private val configs: WidgetConfigStore,
    private val snapshots: WidgetSnapshotStore,
    private val updater: WidgetUpdater,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** False when a tap took the session over: nothing changed, and the refresh should be run again. */
    suspend fun refresh(): Boolean {
        val ids = configs.allIds()
        if (ids.isEmpty()) return true
        when (val result = entities.refresh(ids)) {
            is RefreshResult.Ok -> snapshots.update { snap ->
                val tiles = ids.mapNotNull { id ->
                    TileMapper.map(result.entities[id], result.states[id], snap.tiles[id], result.historyEnabled, result.complete)?.let { id to it }
                }.toMap()
                snap.copy(tiles = tiles, link = LinkStatus.FRESH, lastFresh = now())
            }
            is RefreshResult.Failed -> snapshots.update { it.copy(link = result.reason.toLink()) }
            RefreshResult.Preempted -> return false
        }
        updater.updateAll()
        return true
    }

    /** Shows the tile as pending ("…") and redraws, once per send: [send] does it before connecting, a tap before [ask]. */
    suspend fun markPending(id: String) {
        val at = now()
        snapshots.update { snap ->
            val tile = snap.tiles[id] ?: return@update snap
            snap.copy(tiles = snap.tiles + (id to tile.copy(status = TileStatus.PENDING, pendingSince = at)))
        }
        updater.updateAll()
    }

    /** [code] goes into the command only; it is never written to the snapshot. [limits] make it a direct try from a tap. */
    suspend fun send(id: String, command: WidgetCommand, code: String?, limits: SendLimits? = null): SendOutcome {
        markPending(id)
        return settle(id, ask(id, command, code, limits))
    }

    /**
     * Only asks the house, writing and redrawing nothing: a tap acts on the answer before it spends time on a redraw.
     * [beforePublish]: see [WidgetEntities.send].
     */
    suspend fun ask(id: String, command: WidgetCommand, code: String?, limits: SendLimits?, beforePublish: suspend () -> Unit = {}): SendResult =
        entities.send(id, command.toCommand(code), limits, beforePublish)

    /** Writes what the house answered to a send into the tile, and redraws when that changed it. */
    suspend fun settle(id: String, result: SendResult): SendOutcome {
        val outcome = result.outcome()
        // The tile stays pending: either the background job sends it, or a refresh shows what the house answered.
        if (outcome != SendOutcome.DONE) return outcome
        snapshots.update { snap ->
            when (result) {
                is SendResult.Confirmed -> {
                    val tile = TileMapper.map(result.entity, result.state, snap.tiles[id], result.historyEnabled, complete = false)
                    if (tile == null) snap else snap.copy(tiles = snap.tiles + (id to tile), link = LinkStatus.FRESH, lastFresh = now())
                }
                SendResult.NotConfirmed -> snap.markFailed(id)
                SendResult.NotSent, SendResult.Sent -> snap
                is SendResult.Failed -> snap.markFailed(id).copy(link = result.reason.toLink())
            }
        }
        updater.updateAll()
        return outcome
    }

    /** The command could not be sent at all (its code was lost): show "!" on the tile. */
    suspend fun fail(id: String) {
        snapshots.update { it.markFailed(id) }
        updater.updateAll()
    }

    private fun WidgetSnapshot.markFailed(id: String): WidgetSnapshot =
        tiles[id]?.let { copy(tiles = tiles + (id to it.copy(status = TileStatus.FAILED, pendingSince = null))) } ?: this

    private fun Failure.toLink(): LinkStatus = when (this) {
        Failure.OFFLINE -> LinkStatus.OFFLINE
        Failure.AUTH_FAILED -> LinkStatus.AUTH_FAILED
        Failure.NOT_CONFIGURED -> LinkStatus.NOT_CONFIGURED
    }
}
