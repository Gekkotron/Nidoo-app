package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.TransportMode
import com.gekkotron.nidoo.transport.testing.FakeMqttTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The broker's retained replay on real time: a widget session lasts a few seconds, so a replay the source takes longer
 * than that to read leaves the house half-known (2026-12-09: a Fold8 was still 400 messages behind after 8 s, and the
 * retained bridge/state that makes every Zigbee2MQTT entity available was never read).
 */
class MqttDiscoverySourceReplayTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun config(i: Int) =
        """{"command_topic":"s/$i/set","state_topic":"s/$i","availability":[{"topic":"bridge/state","value_template":"{{ value_json.state }}"}],"unique_id":"s$i","name":"S $i","device":{"identifiers":["d$i"],"name":"D $i"}}"""

    @Test
    fun `a replay of a few thousand configs is read in a moment`() = runBlocking {
        val count = 4000
        val transport = FakeMqttTransport().apply { setLink(LinkState.Connected(TransportMode.DIRECT)) }
        val source = MqttDiscoverySource(transport, scope)
        transport.setSubscriptions(setOf("#"))
        for (i in 0 until count) transport.deliver("homeassistant/switch/s$i/config", config(i), retain = true)
        val listed = withTimeoutOrNull(10.seconds) { source.entities.first { it.size == count } }
        assertNotNull(listed, "the house was not listed within 10 s")
        Unit
    }

    @Test
    fun `an entity is never published before its device`() = runBlocking {
        // A batch lists many entities at once; one seen while its device is not published yet shows up by its own
        // name wherever entities and devices are combined (the onboarding device list).
        val transport = FakeMqttTransport().apply { setLink(LinkState.Connected(TransportMode.DIRECT)) }
        val source = MqttDiscoverySource(transport, scope)
        val orphans = mutableListOf<String>()
        val watcher = scope.launch(Dispatchers.Unconfined) {
            source.entities.collect { entities ->
                val devices = source.devices.value
                orphans += entities.values.filter { it.deviceId != null && it.deviceId !in devices }.map { it.uniqueId }
            }
        }
        transport.setSubscriptions(setOf("#"))
        for (i in 0 until 50) transport.deliver("homeassistant/switch/s$i/config", config(i), retain = true)
        withTimeoutOrNull(5.seconds) { source.entities.first { it.size == 50 } }
        watcher.cancel()
        assertTrue(orphans.isEmpty(), "entities published before their device: ${orphans.distinct().take(5)}")
    }

    @Test
    fun `a state message right behind a burst of configs finds its entity`() = runBlocking {
        // Batching the rebuild must not let a state or availability message overtake the configs ahead of it.
        val transport = FakeMqttTransport().apply { setLink(LinkState.Connected(TransportMode.DIRECT)) }
        val source = MqttDiscoverySource(transport, scope)
        transport.setSubscriptions(setOf("#"))
        for (i in 0 until 200) transport.deliver("homeassistant/switch/s$i/config", config(i), retain = true)
        transport.deliver("bridge/state", """{"state":"online"}""", retain = true)
        val available = withTimeoutOrNull(5.seconds) { source.states().first { states -> states["s199"]?.available == true } }
        assertTrue(available != null, "s199 never became available")
    }
}
