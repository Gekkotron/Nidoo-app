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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSenderTest {
    private val snaps = MemSnapshots().apply {
        flow.value = WidgetSnapshot(
            tiles = mapOf(
                "s" to TileSnapshot("s", "Kettle", Kind.SWITCH, TileIcon.SWITCH, TileValue.OnOff(true)),
                "t" to TileSnapshot("t", "Lamp", Kind.SWITCH, TileIcon.SWITCH, TileValue.OnOff(true)),
            ),
        )
    }
    private val scheduler = FakeScheduler()
    private val entities = FakeWidgetEntities()
    private var redraws = 0
    private var redraw: suspend () -> Unit = { redraws++ }
    private val sender = TapSender(WidgetRefresher(entities, MemConfigs(mutableMapOf(1 to WidgetConfig(listOf("s", "t")))), snaps, { redraw() }), scheduler)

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
        // The stored backup is run now, in place: no second job beside it.
        assertEquals(listOf("s" to WidgetCommand.TurnOff as WidgetCommand), scheduler.fired)
        assertTrue(scheduler.sent.isEmpty())
        assertTrue(scheduler.disarmed.isEmpty())
        assertEquals(0, scheduler.now)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_tap_stores_a_backup_of_its_command_before_the_house_is_asked() = runTest {
        var armed: List<Triple<String, String, WidgetCommand>> = emptyList()
        entities.send = {
            armed = scheduler.armed.toList()
            SendResult.NotConfirmed
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf(Triple("backup-0", "s", WidgetCommand.TurnOff as WidgetCommand)), armed)
    }

    @Test
    fun a_tap_whose_process_dies_before_the_publish_leaves_its_backup_stored() = runTest {
        // Android kills the process mid-try: the coroutine never comes back, so only what is on disk is left.
        entities.send = { throw CancellationException("process killed") }
        runCatching { sender.tap("s", WidgetCommand.TurnOff) }
        assertEquals(1, scheduler.armed.size)
        assertTrue(scheduler.disarmed.isEmpty())
        assertTrue(scheduler.fired.isEmpty())
    }

    @Test
    fun a_tap_drops_its_backup_before_the_publish() = runTest {
        var droppedAtPublish: List<String> = emptyList()
        entities.send = { publish ->
            publish()
            droppedAtPublish = scheduler.disarmed.toList()
            SendResult.Sent
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf("backup-0"), droppedAtPublish)
        assertEquals(listOf("backup-0"), scheduler.disarmed)
        assertTrue(scheduler.fired.isEmpty())
        assertEquals(1, scheduler.now)
    }

    @Test
    fun a_confirmed_tap_drops_its_backup_once() = runTest {
        entities.send = { publish ->
            publish()
            SendResult.NotConfirmed
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf("backup-0"), scheduler.disarmed)
        assertTrue(scheduler.fired.isEmpty())
    }

    @Test
    fun a_tap_that_settled_without_publishing_drops_its_backup() = runTest {
        // An entity the house does not list, or a refused login: the job would fail the same way.
        entities.send = { SendResult.NotConfirmed }
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf("backup-0"), scheduler.disarmed)
        assertTrue(scheduler.fired.isEmpty())
    }

    @Test
    fun a_tap_that_went_out_unconfirmed_queues_a_refresh_and_no_job() = runTest {
        entities.send = { publish ->
            publish()
            SendResult.Sent
        }
        sender.tap("s", WidgetCommand.TurnOff)
        assertTrue(scheduler.sent.isEmpty())
        assertTrue(scheduler.fired.isEmpty())
        assertEquals(1, scheduler.now)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_refused_login_does_not_fall_back() = runTest {
        entities.send = { SendResult.Failed(Failure.AUTH_FAILED) }
        sender.tap("s", WidgetCommand.TurnOff)
        assertTrue(scheduler.sent.isEmpty())
        assertTrue(scheduler.fired.isEmpty())
        assertEquals(listOf("backup-0"), scheduler.disarmed)
        assertEquals(TileStatus.FAILED, status())
    }

    @Test
    fun a_tap_sends_with_the_tap_limits() = runTest {
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf<SendLimits?>(SendLimits.TAP), entities.limitsSeen)
    }

    @Test
    fun a_tap_behind_a_queued_send_for_its_tile_joins_the_queue_instead_of_overtaking_it() = runTest {
        scheduler.queued += "s"
        sender.tap("s", WidgetCommand.TurnOn)
        assertTrue(entities.idsSent.isEmpty())
        assertEquals(listOf(Triple("s", WidgetCommand.TurnOn as WidgetCommand, null as String?)), scheduler.sent)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_queued_send_for_another_tile_does_not_hold_a_tap_back() = runTest {
        scheduler.queued += "t"
        sender.tap("s", WidgetCommand.TurnOff)
        assertEquals(listOf("s"), entities.idsSent)
        assertTrue(scheduler.sent.isEmpty())
    }

    @Test
    fun a_second_tap_during_a_direct_try_that_falls_back_queues_behind_the_first() = runTest {
        val answer = CompletableDeferred<SendResult>()
        entities.send = { answer.await() }
        launch { sender.tap("s", WidgetCommand.TurnOff) }
        runCurrent()
        launch { sender.tap("s", WidgetCommand.TurnOn) }
        runCurrent()
        answer.complete(SendResult.NotSent)
        runCurrent()
        assertEquals(1, entities.idsSent.size)
        // The first tap's backup is fired, then the second tap is queued behind it.
        assertEquals(listOf<Pair<String, WidgetCommand>>("s" to WidgetCommand.TurnOff, "s" to WidgetCommand.TurnOn), scheduler.jobs)
        assertEquals(listOf<Triple<String, WidgetCommand, String?>>(Triple("s", WidgetCommand.TurnOn, null)), scheduler.sent)
    }

    @Test
    fun a_second_tap_during_a_direct_try_that_settles_goes_to_the_queue_after_it() = runTest {
        val answer = CompletableDeferred<SendResult>()
        entities.send = { answer.await() }
        launch { sender.tap("s", WidgetCommand.TurnOff) }
        runCurrent()
        launch { sender.tap("s", WidgetCommand.TurnOn) }
        runCurrent()
        answer.complete(SendResult.NotConfirmed)
        runCurrent()
        // The second tap is not tried directly: the first one used up its time, and the tap must end inside its broadcast.
        assertEquals(1, entities.idsSent.size)
        assertEquals(listOf<Triple<String, WidgetCommand, String?>>(Triple("s", WidgetCommand.TurnOn, null)), scheduler.sent)
        assertEquals(TileStatus.PENDING, status())
    }

    @Test
    fun a_direct_try_on_one_tile_does_not_hold_back_a_tap_on_another() = runTest {
        val answer = CompletableDeferred<SendResult>()
        entities.send = { if (entities.idsSent.last() == "s") answer.await() else SendResult.NotConfirmed }
        launch { sender.tap("s", WidgetCommand.TurnOff) }
        runCurrent()
        sender.tap("t", WidgetCommand.TurnOff)
        assertEquals(listOf("s", "t"), entities.idsSent)
        assertTrue(scheduler.sent.isEmpty())
        answer.complete(SendResult.NotConfirmed)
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
        assertEquals(1, scheduler.fired.size)
        assertEquals(0, scheduler.now)
        assertEquals(0L, currentTime)
    }
}
