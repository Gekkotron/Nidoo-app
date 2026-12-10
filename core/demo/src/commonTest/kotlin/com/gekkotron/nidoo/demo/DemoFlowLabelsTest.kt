package com.gekkotron.nidoo.demo

import com.gekkotron.nidoo.flows.DemoFlowsClient
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.flows.LabelAction
import com.gekkotron.nidoo.source.MqttDiscoverySource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The demo house's flows and labels, end to end: demo broker → discovery source → flows repository → demo client. */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoFlowLabelsTest {
    private class Harness(val repository: FlowsRepository)

    private fun TestScope.start(): Harness {
        val broker = DemoBroker(backgroundScope)
        lateinit var repository: FlowsRepository
        repository = FlowsRepository(DemoFlowsClient({ repository.flows.value }, broker), backgroundScope)
        MqttDiscoverySource(broker, backgroundScope, flowsSink = repository)
        runCurrent()
        advanceTimeBy(MqttDiscoverySource.SUBSCRIPTION_DEBOUNCE.inWholeMilliseconds + 1)
        runCurrent()
        return Harness(repository)
    }

    private fun Harness.enabled(id: String) = repository.flows.value.flows.single { it.id == id }.enabled

    @Test
    fun `the demo's flows and catalog reach the repository`() = runTest {
        val h = start()
        assertEquals(6, h.repository.flows.value.flows.size)
        assertEquals(listOf("winter", "summer", "holidays"), h.repository.flows.value.catalog.labels.map { it.id })
    }

    @Test
    fun `picking Summer switches the season's flows and makes it current`() = runTest {
        val h = start()
        val result = h.repository.switchLabel("summer", LabelAction.Pick).getOrThrow()
        runCurrent()
        assertEquals(setOf("demo_afternoon_cooling", "demo_shade_shutters"), result.enabled.toSet())
        assertEquals(setOf("demo_morning_heating", "demo_night_setback"), result.disabled.toSet())
        assertTrue(h.enabled("demo_afternoon_cooling"))
        assertTrue(!h.enabled("demo_morning_heating"))
        assertTrue(h.enabled("demo_morning_coffee"), "a flow with no label of the choice is left alone")
        assertEquals("summer", h.repository.flows.value.catalog.choices.single().current)
    }

    @Test
    fun `turning Holidays on - then setting a flow's labels`() = runTest {
        val h = start()
        h.repository.switchLabel("holidays", LabelAction.On).getOrThrow()
        runCurrent()
        assertTrue(h.enabled("demo_presence_lights"))
        h.repository.setLabels("demo_morning_coffee", listOf("winter")).getOrThrow()
        runCurrent()
        assertEquals(listOf("winter"), h.repository.flows.value.flows.single { it.id == "demo_morning_coffee" }.labels)
    }

    @Test
    fun `a toggle works in the demo`() = runTest {
        val h = start()
        assertTrue(h.repository.setEnabled("demo_morning_coffee", false).isSuccess)
        runCurrent()
        assertTrue(!h.enabled("demo_morning_coffee"))
    }
}
