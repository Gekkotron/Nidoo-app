package com.gekkotron.nidoo.feature.widget.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetSchedulerTest {
    private lateinit var wm: WorkManager
    private lateinit var scheduler: WorkManagerWidgetScheduler

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        wm = WorkManager.getInstance(context)
        scheduler = WorkManagerWidgetScheduler { wm }
    }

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
