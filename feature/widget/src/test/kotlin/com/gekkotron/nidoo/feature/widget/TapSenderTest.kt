package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.TileIcon
import com.gekkotron.nidoo.feature.widget.model.TileSnapshot
import com.gekkotron.nidoo.feature.widget.model.TileStatus
import com.gekkotron.nidoo.feature.widget.model.TileValue
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.model.WidgetConfig
import com.gekkotron.nidoo.feature.widget.model.WidgetSnapshot
import com.gekkotron.nidoo.feature.widget.testing.FakeScheduler
import com.gekkotron.nidoo.feature.widget.testing.FakeWidgetEntities
import com.gekkotron.nidoo.feature.widget.testing.MemConfigs
import com.gekkotron.nidoo.feature.widget.testing.MemSnapshots
import com.gekkotron.nidoo.model.Kind
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSenderTest {
    private val snaps = MemSnapshots().apply {
        flow.value = WidgetSnapshot(tiles = mapOf("s" to TileSnapshot("s", "Kettle", Kind.SWITCH, TileIcon.SWITCH, TileValue.OnOff(true))))
    }
    private val scheduler = FakeScheduler()
    private val entities = FakeWidgetEntities()
    private var redraws = 0
    private var redraw: suspend () -> Unit = { redraws++ }
    private val sender = TapSender(WidgetRefresher(entities, MemConfigs(mutableMapOf(1 to WidgetConfig(listOf("s")))), snaps, { redraw() }), scheduler)

    private fun status() = snaps.flow.value.tiles["s"]?.status

    @Test
    fun a_tap_shows_pending_before_the_house_is_asked() = runTest {
        var seen: TileStatus? = null
        entities.send = {
            seen = status()
            SendResult.NotConfirmed
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(TileStatus.PENDING, seen)
    }

    @Test
    fun a_tap_redraws_to_pending_once() = runTest {
        // Not sent leaves the tile pending with no further redraw, so every redraw counted is the pending one.
        entities.send = { SendResult.NotSent }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(1, redraws)
    }

    @Test
    fun a_tap_that_settled_never_touches_the_scheduler() = runTest {
        sender.tap("s", WidgetCommand.TurnOff)
        assertTrue(scheduler.sent.isEmpty())
        assertEquals(0, scheduler.now)
        assertEquals(TileStatus.FAILED, status())
    }

    @Test
    fun a_tap_that_was_not_sent_falls_back_to_the_job_exactly_once() = runTest {
        entities.send = { SendResult.NotSent }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf(Triple("s", WidgetCommand.TurnOff as WidgetCommand, null as String?)), scheduler.sent)
        assertEquals(0, scheduler.now)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_tap_that_went_out_unconfirmed_queues_a_refresh_and_no_job() = runTest {
        entities.send = { SendResult.Sent }
        sender.tap("s", WidgetCommand.TurnOff)
        assertTrue(scheduler.sent.isEmpty())
        assertEquals(1, scheduler.now)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_refused_login_does_not_fall_back() = runTest {
        entities.send = { SendResult.Failed(Failure.AUTH_FAILED) }
        sender.tap("s", WidgetCommand.TurnOff)
        assertTrue(scheduler.sent.isEmpty())
        assertEquals(TileStatus.FAILED, status())
    }

    @Test
    fun a_tap_sends_with_the_tap_limits() = runTest {
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf<SendLimits?>(SendLimits.TAP), entities.limitsSeen)
    }

    @Test
    fun a_tap_redraws_once_before_and_once_after_the_send() = runTest {
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(2, redraws)
    }

    @Test
    fun the_whole_tap_fits_inside_the_broadcast_limit_with_room_for_a_cold_start() {
        assertEquals(TapSender.REDRAW * 2 + SendLimits.TAP.total, TapSender.BOUND)
        assertTrue("${TapSender.BOUND}", TapSender.BOUND + TapSender.COLD_START <= TapSender.BROADCAST_LIMIT)
    }

    @Test
    fun hanging_redraws_never_hold_a_tap_past_its_bound() = runTest {
        redraw = { awaitCancellation() }
        entities.send = {
            delay(SendLimits.TAP.total)
            SendResult.NotConfirmed
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(TapSender.BOUND.inWholeMilliseconds, currentTime)
        // The tile was written; a refresh redraws what the cut redraw did not.
        assertEquals(TileStatus.FAILED, status())
        assertEquals(1, scheduler.now)
    }

    @Test
    fun the_fallback_is_queued_before_any_redraw_after_the_send() = runTest {
        entities.send = {
            redraw = { awaitCancellation() }
            SendResult.NotSent
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(1, scheduler.sent.size)
        assertEquals(0, scheduler.now)
        assertEquals(0L, currentTime)
    }
}
