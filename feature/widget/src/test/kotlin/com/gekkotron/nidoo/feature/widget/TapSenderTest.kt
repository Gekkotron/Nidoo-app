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
    private val sender = TapSender(WidgetRefresher(entities, MemConfigs(mutableMapOf(1 to WidgetConfig(listOf("s")))), snaps, {}), scheduler)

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
        assertEquals(listOf(Triple("backup-0", "s", WidgetCommand.TurnOff as WidgetCommand)), scheduler.fired)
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
}
