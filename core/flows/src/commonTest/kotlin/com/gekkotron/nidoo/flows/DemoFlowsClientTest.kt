package com.gekkotron.nidoo.flows

import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.TransportMode
import com.gekkotron.nidoo.transport.testing.FakeMqttTransport
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DemoFlowsClientTest {
    private val catalog = FlowLabelCatalog(
        labels = listOf(
            FlowLabel("winter", "Winter", "blue", "season"),
            FlowLabel("summer", "Summer", "amber", "season"),
            FlowLabel("holidays", "Holidays", "green"),
        ),
        choices = listOf(FlowChoice("season", "Season", "winter")),
    )
    private var snap = FlowsSnapshot(
        isSettled = true,
        flows = listOf(
            FlowDto("heat", "Heat", enabled = true, labels = listOf("winter")),
            FlowDto("cool", "Cool", enabled = false, labels = listOf("summer")),
        ),
        catalog = catalog,
    )
    private val published = mutableListOf<Pair<String, String>>()
    private val client = DemoFlowsClient({ snap }, { t, p -> published += t to p })

    private fun publishedFlow(id: String) =
        flowsJson.decodeFromString<FlowDto>(published.last { it.first == FLOW_TOPIC_PREFIX + id }.second)

    @Test
    fun `setEnabled republishes the flow with its new state`() = runTest {
        assertTrue(client.setEnabled("cool", true).isSuccess)
        assertEquals(FlowDto("cool", "Cool", enabled = true, labels = listOf("summer")), publishedFlow("cool"))
    }

    @Test
    fun `an unknown flow is a 404`() = runTest {
        assertEquals(404, assertIs<FlowsHttpError>(client.setEnabled("nope", true).exceptionOrNull()).status)
        assertTrue(published.isEmpty())
    }

    @Test
    fun `rename republishes the flow under its trimmed name and refuses a blank one`() = runTest {
        assertTrue(client.rename("heat", "  Warm up ").isSuccess)
        assertEquals(FlowDto("heat", "Warm up", enabled = true, labels = listOf("winter")), publishedFlow("heat"))
        published.clear()
        assertEquals(422, assertIs<FlowsHttpError>(client.rename("heat", "   ").exceptionOrNull()).status)
        assertTrue(published.isEmpty())
    }

    @Test
    fun `rename refuses an overlong name like the hub - counting characters after the trim`() = runTest {
        val longest = "é".repeat(FLOW_NAME_MAX_LENGTH)
        assertTrue(client.rename("heat", " $longest ").isSuccess)
        assertEquals(longest, publishedFlow("heat").name)
        published.clear()
        assertEquals(422, assertIs<FlowsHttpError>(client.rename("heat", longest + "e").exceptionOrNull()).status)
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a name's length counts code points - so an emoji is one character`() {
        assertFalse(isFlowNameTooLong("🌅".repeat(FLOW_NAME_MAX_LENGTH)))
        assertTrue(isFlowNameTooLong("🌅".repeat(FLOW_NAME_MAX_LENGTH + 1)))
        assertFalse(isFlowNameTooLong("  " + "a".repeat(FLOW_NAME_MAX_LENGTH) + "  "))
    }

    @Test
    fun `setLabels sorts - de-duplicates and refuses a label the catalog lacks`() = runTest {
        assertTrue(client.setLabels("heat", listOf("winter", "holidays", "winter")).isSuccess)
        assertEquals(listOf("holidays", "winter"), publishedFlow("heat").labels)
        assertEquals(422, assertIs<FlowsHttpError>(client.setLabels("heat", listOf("ghost")).exceptionOrNull()).status)
    }

    @Test
    fun `a label already on the flow is kept even when the catalog lost it`() = runTest {
        snap = snap.copy(flows = listOf(FlowDto("old", "Old", labels = listOf("ghost"))))
        assertTrue(client.setLabels("old", listOf("ghost", "winter")).isSuccess)
        assertEquals(listOf("ghost", "winter"), publishedFlow("old").labels)
    }

    @Test
    fun `setArea republishes the flow in its new room - and null takes it out`() = runTest {
        assertTrue(client.setArea("heat", "kitchen").isSuccess)
        assertEquals("kitchen", publishedFlow("heat").area)
        snap = snap.copy(flows = snap.flows.map { if (it.id == "heat") it.copy(area = "kitchen") else it })
        assertTrue(client.setArea("heat", null).isSuccess)
        assertEquals(null, publishedFlow("heat").area)
        assertEquals(404, assertIs<FlowsHttpError>(client.setArea("nope", "kitchen").exceptionOrNull()).status)
    }

    @Test
    fun `a pick switches the flows and publishes the new current label`() = runTest {
        val result = client.switchLabel("summer", LabelAction.Pick).getOrThrow()
        assertEquals(LabelSwitchResult("summer", "pick", enabled = listOf("cool"), disabled = listOf("heat")), result)
        assertEquals(true, publishedFlow("cool").enabled)
        assertEquals(false, publishedFlow("heat").enabled)
        val newCatalog = parseFlowLabelCatalog(published.last { it.first == FLOW_LABELS_TOPIC }.second)!!
        assertEquals("summer", newCatalog.choices.single().current)
    }

    @Test
    fun `turning a label on publishes no catalog - and a refused switch publishes nothing`() = runTest {
        client.switchLabel("winter", LabelAction.Off).getOrThrow()
        assertTrue(published.none { it.first == FLOW_LABELS_TOPIC })
        published.clear()
        assertEquals(422, assertIs<FlowsHttpError>(client.switchLabel("holidays", LabelAction.Pick).exceptionOrNull()).status)
        assertTrue(published.isEmpty())
    }

    @Test
    fun `over a transport it publishes retained - and only to the demo broker`() = runTest {
        val transport = FakeMqttTransport()
        transport.setLink(LinkState.Connected(TransportMode.DEMO))
        val demo = DemoFlowsClient({ snap }, transport)
        assertTrue(demo.setEnabled("cool", true).isSuccess)
        val message = transport.published.single()
        assertEquals(FLOW_TOPIC_PREFIX + "cool", message.topic)
        assertTrue(message.retained)
        transport.setLink(LinkState.Connected(TransportMode.DIRECT))
        assertTrue(demo.setEnabled("cool", false).isFailure)
        assertEquals(1, transport.published.size)
    }
}
