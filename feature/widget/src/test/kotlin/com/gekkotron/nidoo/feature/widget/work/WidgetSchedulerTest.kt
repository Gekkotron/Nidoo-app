package com.gekkotron.nidoo.feature.widget.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.gekkotron.nidoo.feature.widget.SendLimits
import com.gekkotron.nidoo.feature.widget.SendResult
import com.gekkotron.nidoo.feature.widget.WidgetEntities
import com.gekkotron.nidoo.feature.widget.WidgetRefresher
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.feature.widget.testing.FakeWidgetEntities
import com.gekkotron.nidoo.feature.widget.testing.MemConfigs
import com.gekkotron.nidoo.feature.widget.testing.MemSnapshots
import com.gekkotron.nidoo.model.Command
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WidgetSchedulerTest {
    private lateinit var wm: WorkManager
    private lateinit var scheduler: WorkManagerWidgetScheduler

    private val sent = mutableListOf<Command>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // The real worker behind the jobs, over a house that records what it was sent.
        val entities = FakeWidgetEntities(send = { SendResult.NotConfirmed })
        val recording = object : WidgetEntities by entities {
            override suspend fun send(id: String, command: Command, limits: SendLimits?, beforePublish: suspend () -> Unit): SendResult {
                sent += command
                return entities.send(id, command, limits, beforePublish)
            }
        }
        val refresher = WidgetRefresher(recording, MemConfigs(), MemSnapshots(), {})
        val configuration = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setWorkerFactory(WidgetWorkerFactory { refresher })
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        wm = WorkManager.getInstance(context)
        scheduler = WorkManagerWidgetScheduler { wm }
    }

    private fun backup(key: String) = wm.getWorkInfoById(UUID.fromString(key)).get()!!

    private fun periodic() = wm.getWorkInfosForUniqueWork(WorkManagerWidgetScheduler.PERIODIC).get()

    @Test
    fun ensure_periodic_twice_keeps_one_work_with_the_same_id() {
        scheduler.ensurePeriodic()
        val first = periodic().single().id
        scheduler.ensurePeriodic()
        assertEquals(first, periodic().single().id)
    }

    @Test
    fun cancel_periodic_cancels() {
        scheduler.ensurePeriodic()
        scheduler.cancelPeriodic()
        assertEquals(WorkInfo.State.CANCELLED, periodic().single().state)
    }

    @Test
    fun refresh_now_replaces_a_queued_refresh() {
        scheduler.refreshNow()
        scheduler.refreshNow()
        val active = wm.getWorkInfosForUniqueWork(WorkManagerWidgetScheduler.NOW).get().filter { !it.state.isFinished }
        assertEquals(1, active.size)
    }

    @Test
    fun send_enqueues_one_tagged_command() = runTest {
        scheduler.send("a", WidgetCommand.Disarm, "1234")
        assertEquals(1, wm.getWorkInfosByTag(WorkManagerWidgetScheduler.TAG_COMMAND).get().size)
    }

    @Test
    fun send_waits_for_a_network() = runTest {
        scheduler.send("a", WidgetCommand.TurnOn, null)
        val work = wm.getWorkInfosByTag(WorkManagerWidgetScheduler.TAG_COMMAND).get().single()
        assertEquals(androidx.work.NetworkType.CONNECTED, work.constraints.requiredNetworkType)
    }

    @Test
    fun a_tap_backup_is_stored_to_run_after_the_direct_try_and_waits_for_a_network() = runBlocking {
        val key = scheduler.arm("a", WidgetCommand.TurnOn)
        val work = backup(key)
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(WorkManagerWidgetScheduler.TAP_BACKUP_DELAY.inWholeMilliseconds, work.initialDelayMillis)
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)
        assertTrue(WorkManagerWidgetScheduler.TAG_COMMAND in work.tags)
    }

    @Test
    fun each_tap_gets_its_own_backup() = runBlocking {
        assertNotEquals(scheduler.arm("a", WidgetCommand.TurnOn), scheduler.arm("a", WidgetCommand.TurnOff))
    }

    @Test
    fun a_stored_backup_is_a_queued_send_of_its_tile_until_it_is_dropped() = runBlocking {
        // After a process death the backup is all that is left of the tap: a later tap must queue behind it.
        val key = scheduler.arm("a", WidgetCommand.TurnOff)
        assertTrue(scheduler.hasQueuedSend("a"))
        scheduler.send("a", WidgetCommand.TurnOn, null)
        assertEquals(WorkInfo.State.BLOCKED, commands("a").single { it.id != backup(key).id }.state)
        scheduler.disarm(key)
        assertFalse(scheduler.hasQueuedSend("a"))
    }

    @Test
    fun the_backup_waits_out_the_whole_direct_try_and_runs_before_the_worker_drops_it() {
        // Earlier, it could send while the try may still publish or hand the command to a job: a double send.
        assertTrue(WorkManagerWidgetScheduler.TAP_BACKUP_DELAY > SendLimits.TAP.total)
        assertTrue(WorkManagerWidgetScheduler.TAP_BACKUP_DELAY.inWholeMilliseconds < WidgetCommandWorker.MAX_DELAY_MS)
    }

    @Test
    fun a_stored_backup_sends_the_command_with_nothing_left_of_the_tap() = runBlocking {
        val key = scheduler.arm("a", WidgetCommand.TurnOn)
        // The process died: only the stored job is left, and the system runs it once its delay and network are met.
        val id = backup(key).id
        val driver = WorkManagerTestInitHelper.getTestDriver(ApplicationProvider.getApplicationContext())!!
        driver.setInitialDelayMet(id)
        driver.setAllConstraintsMet(id)
        assertEquals(WorkInfo.State.SUCCEEDED, backup(key).state)
        assertEquals(listOf<Command>(Command.TurnOn()), sent)
    }

    @Test
    fun a_disarmed_backup_never_runs() = runBlocking {
        val key = scheduler.arm("a", WidgetCommand.TurnOn)
        scheduler.disarm(key)
        assertEquals(WorkInfo.State.CANCELLED, backup(key).state)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun firing_a_backup_replaces_it_with_one_that_runs_now() = runBlocking {
        val key = scheduler.arm("a", WidgetCommand.TurnOn)
        scheduler.fire("a", WidgetCommand.TurnOn)
        val active = commands("a").filter { !it.state.isFinished }
        // One job in all: the delayed copy is gone, so the command goes out once.
        assertEquals(1, active.size)
        assertEquals(0L, active.single().initialDelayMillis)
        val driver = WorkManagerTestInitHelper.getTestDriver(ApplicationProvider.getApplicationContext())!!
        driver.setAllConstraintsMet(active.single().id)
        assertEquals(listOf<Command>(Command.TurnOn()), sent)
    }

    @Test
    fun a_send_after_a_fired_backup_waits_behind_it() = runBlocking {
        scheduler.arm("a", WidgetCommand.TurnOff)
        scheduler.fire("a", WidgetCommand.TurnOff)
        scheduler.send("a", WidgetCommand.TurnOn, null)
        // The fallback of the first tap, then the second tap: tap order.
        assertEquals(listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED), commands("a").filter { !it.state.isFinished }.map { it.state }.sorted())
    }

    @Test
    fun a_backup_fired_after_its_drop_was_stored_still_runs_now() = runBlocking {
        // The try dropped the backup to publish, then gave up before claiming it: the command goes to a job after all.
        val key = scheduler.arm("a", WidgetCommand.TurnOn)
        scheduler.disarm(key)
        scheduler.fire("a", WidgetCommand.TurnOn)
        assertEquals(1, commands("a").count { !it.state.isFinished })
    }

    private fun commands(id: String) = wm.getWorkInfosForUniqueWork(WorkManagerWidgetScheduler.commandWork(id)).get()

    @Test
    fun sends_for_one_tile_run_one_after_the_other_in_order() = runTest {
        scheduler.send("a", WidgetCommand.TurnOff, null)
        scheduler.send("a", WidgetCommand.TurnOn, null)
        val states = commands("a").map { it.state }.sorted()
        // The second waits on the first: a later tap can never overtake an earlier one.
        assertEquals(listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED), states)
    }

    @Test
    fun sends_for_two_tiles_do_not_wait_on_each_other() = runTest {
        scheduler.send("a", WidgetCommand.TurnOff, null)
        scheduler.send("b", WidgetCommand.TurnOff, null)
        assertEquals(WorkInfo.State.ENQUEUED, commands("a").single().state)
        assertEquals(WorkInfo.State.ENQUEUED, commands("b").single().state)
    }

    @Test
    fun a_send_after_the_chain_ended_starts_a_new_one() = runTest {
        scheduler.send("a", WidgetCommand.TurnOff, null)
        wm.cancelUniqueWork(WorkManagerWidgetScheduler.commandWork("a")).result.get()
        scheduler.send("a", WidgetCommand.TurnOn, null)
        assertEquals(1, commands("a").count { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test
    fun has_queued_send_while_a_tile_command_is_unfinished() = runTest {
        assertFalse(scheduler.hasQueuedSend("a"))
        scheduler.send("a", WidgetCommand.TurnOff, null)
        assertTrue(scheduler.hasQueuedSend("a"))
        assertFalse(scheduler.hasQueuedSend("b"))
        wm.cancelUniqueWork(WorkManagerWidgetScheduler.commandWork("a")).result.get()
        assertFalse(scheduler.hasQueuedSend("a"))
    }
}
