package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.model.StateValue
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.model.UiOverrides
import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.TransportMode
import com.gekkotron.nidoo.transport.testing.FakeMqttTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Entity cache (spec 2026-09-25): journal, restore, prune and settle. */
@OptIn(ExperimentalCoroutinesApi::class)
class EntityCacheSourceTest {
    private val lightTopic = "homeassistant/light/0x01/light/config"
    private val lightId = "0x01_light_zigbee2mqtt"
    private val lightConfig =
        """{"schema":"json","command_topic":"z2m/lampe/set","state_topic":"z2m/lampe","brightness":true,"unique_id":"$lightId","name":null,"device":{"identifiers":["z_lampe"],"name":"Lampe","suggested_area":"Salon"}}"""
    private val cached = mapOf(
        lightTopic to lightConfig,
        "z2m/lampe" to """{"state":"ON","brightness":254}""",
        "nidoo/ui/$lightId" to UiOverrides.encode(UiOverride(name = "Plafonnier")),
    )

    private fun offline() = FakeMqttTransport().apply { setLink(LinkState.Offline("test")) }

    /** Offline by default, like a cold start away from home. */
    private fun TestScope.start(transport: FakeMqttTransport = offline()) =
        transport to MqttDiscoverySource(transport, backgroundScope).also { runCurrent() }

    private fun TestScope.debounce() {
        advanceTimeBy(MqttDiscoverySource.SUBSCRIPTION_DEBOUNCE.inWholeMilliseconds + 1)
        runCurrent()
    }

    @Test
    fun `a restored entity becomes available on the retained bridge state replayed after connecting`() = runTest {
        // The widget's short session on the phone: the house comes from the cache, which lost bridge/state; the
        // broker replays it once the state topics are subscribed. The light must then be available.
        val ledTopic = "homeassistant/light/0x1051dbfffe1a4058/light/config"
        val ledId = "0x1051dbfffe1a4058_light_zigbee2mqtt"
        val ledConfig = """{"availability":[{"topic":"zigbee2mqtt/bridge/state","value_template":"{{ value_json.state }}"}],"brightness":true,"brightness_scale":254,"command_topic":"zigbee2mqtt/rooms/julien/leds/set","effect":true,"effect_list":["solid","breathe"],"name":null,"object_id":"rooms/julien/leds","schema":"json","state_topic":"zigbee2mqtt/rooms/julien/leds","supported_color_modes":["xy"],"unique_id":"$ledId","device":{"identifiers":["zigbee2mqtt_0x1051dbfffe1a4058"],"name":"rooms/julien/leds"}}"""
        val transport = FakeMqttTransport()
        transport.retain(ledTopic, ledConfig)
        transport.retain("zigbee2mqtt/bridge/state", """{"state":"online"}""")
        transport.retain("zigbee2mqtt/rooms/julien/leds", """{"state":"OFF","brightness":39}""")
        val (_, source) = start(transport)
        source.restore(mapOf(ledTopic to ledConfig))
        runCurrent()
        source.subscribeStatesNow()
        runCurrent()
        debounce()
        assertTrue(source.states().first().getValue(ledId).available, "${source.states().first()[ledId]}")
    }

    @Test
    fun `restore builds the house with stale states while offline`() = runTest {
        val (_, source) = start()
        source.restore(cached)
        runCurrent()
        val light = source.entities.value.getValue(lightId)
        assertEquals("Plafonnier", light.name)
        assertEquals("Salon", light.area)
        val state = source.states().first().getValue(lightId)
        assertEquals(true, (state.value as StateValue.Light).on)
        assertTrue(state.stale)
    }

    @Test
    fun `restore replays configs before states whatever the map order`() = runTest {
        val (_, source) = start()
        source.restore(linkedMapOf("z2m/lampe" to """{"state":"ON"}""", lightTopic to lightConfig))
        runCurrent()
        assertTrue(source.states().first().getValue(lightId).stale)
    }

    @Test
    fun `live data wins over a restore that finishes later`() = runTest {
        val transport = offline()
        transport.deliver(lightTopic, lightConfig, retain = true)
        val (_, source) = start(transport)
        debounce()
        transport.deliver("z2m/lampe", """{"state":"OFF"}""")
        runCurrent()

        source.restore(cached)
        runCurrent()
        val state = source.states().first().getValue(lightId)
        assertEquals(false, (state.value as StateValue.Light).on)
        assertFalse(state.stale)
    }

    @Test
    fun `the journal holds the topics that build the output - and drops removed ones`() = runTest {
        val (transport, source) = start(FakeMqttTransport())
        transport.deliver(lightTopic, lightConfig, retain = true)
        runCurrent()
        debounce()
        transport.deliver("z2m/lampe", """{"state":"ON"}""")
        transport.deliver("homeassistant/status", "online")
        runCurrent()
        assertEquals(setOf(lightTopic, "z2m/lampe"), source.journal().keys)

        val before = source.journalVersion.value
        transport.deliver(lightTopic, "", retain = true)
        runCurrent()
        assertTrue(source.journalVersion.value > before)
        assertEquals(emptySet(), source.journal().keys)
    }

    private val quiet = MqttDiscoverySource.SETTLE_QUIET.inWholeMilliseconds
    private val connected = LinkState.Connected(TransportMode.DIRECT)
    private val otherTopic = "homeassistant/switch/sw1/switch/config"
    private val otherConfig = """{"command_topic":"sw/sw1/set","state_topic":"sw/sw1","unique_id":"sw1"}"""

    @Test
    fun `connected without any live traffic never prunes`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        transport.setLink(connected)
        runCurrent()
        advanceTimeBy(MqttDiscoverySource.SETTLE_MAX.inWholeMilliseconds * 2)
        runCurrent()
        assertTrue(lightId in source.entities.value)
        assertTrue(source.states().first().getValue(lightId).stale)
    }

    @Test
    fun `a link that drops before the replay does not prune - and the next connection settles`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        transport.setLink(connected)
        transport.deliver(otherTopic, otherConfig, retain = true)
        runCurrent()
        transport.setLink(LinkState.Reconnecting(1))
        advanceTimeBy(MqttDiscoverySource.SETTLE_MAX.inWholeMilliseconds * 2)
        runCurrent()
        assertTrue(lightId in source.entities.value)

        transport.setLink(connected)
        transport.deliver(otherTopic, otherConfig, retain = true)
        runCurrent()
        advanceTimeBy(quiet + 1)
        runCurrent()
        assertFalse(lightId in source.entities.value)
    }

    @Test
    fun `steady updates on known topics do not delay settling`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        transport.setLink(connected)
        transport.deliver(otherTopic, otherConfig, retain = true)
        runCurrent()
        repeat(6) {
            advanceTimeBy(500)
            transport.deliver(otherTopic, otherConfig, retain = true)
            runCurrent()
        }
        assertFalse(lightId in source.entities.value)
    }

    @Test
    fun `the alarm code never reaches the journal`() = runTest {
        val (transport, source) = start(FakeMqttTransport())
        val alarmTopic = "homeassistant/alarm_control_panel/a1/config"
        transport.deliver(alarmTopic, """{"command_topic":"al/set","state_topic":"al","unique_id":"a1","code":"4321"}""", retain = true)
        runCurrent()
        val cachedAlarm = source.journal().getValue(alarmTopic)
        assertFalse("4321" in cachedAlarm)
        assertTrue("\"unique_id\":\"a1\"" in cachedAlarm)
    }

    @Test
    fun `after connecting - restored configs the broker no longer holds are pruned with their override`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        runCurrent()
        transport.setLink(connected)
        transport.deliver(otherTopic, otherConfig, retain = true) // the broker's replay holds another device only
        runCurrent()
        assertTrue(lightId in source.entities.value)

        advanceTimeBy(quiet + 1)
        runCurrent()
        assertFalse(lightId in source.entities.value)
        assertEquals(setOf(otherTopic), source.journal().keys)
    }

    @Test
    fun `configs re-sent live survive and every state is settled`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        runCurrent()
        transport.setLink(connected)
        transport.deliver(lightTopic, lightConfig, retain = true) // the broker's retained replay
        runCurrent()
        // The replay lands in the first window, so settling takes one more quiet window.
        advanceTimeBy(2 * quiet + 1)
        runCurrent()
        val light = source.entities.value.getValue(lightId)
        assertEquals("Salon", light.area)
        // The override was only restored, never re-sent: it is gone, so the name falls back.
        assertEquals("Lampe", light.name)
        // Its state was only restored, never re-sent: back to unknown, not shown as current.
        val state = source.states().first().getValue(lightId)
        assertFalse(state.stale)
        assertEquals(StateValue.Unknown, state.value)
    }

    @Test
    fun `a steady stream still settles by the cap`() = runTest {
        val (transport, source) = start()
        source.restore(cached)
        runCurrent()
        transport.setLink(connected)
        runCurrent()
        repeat(12) {
            transport.deliver("homeassistant/noise/$it", "x") // subscribed, so it counts as live traffic
            advanceTimeBy(1_000)
            runCurrent()
        }
        assertFalse(lightId in source.entities.value)
    }

    @Test
    fun `a restore that arrives after settle is ignored`() = runTest {
        val (transport, source) = start(FakeMqttTransport())
        transport.deliver(otherTopic, otherConfig, retain = true)
        runCurrent()
        advanceTimeBy(quiet + 1)
        runCurrent()
        source.restore(cached)
        runCurrent()
        assertFalse(lightId in source.entities.value)
        assertEquals(setOf(otherTopic), source.journal().keys)
    }
}
