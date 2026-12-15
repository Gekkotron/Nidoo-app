package com.gekkotron.nidoo.connection

import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.EntityCache
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.data.RoutePreference
import com.gekkotron.nidoo.feature.widget.CatalogResult
import com.gekkotron.nidoo.feature.widget.Failure
import com.gekkotron.nidoo.feature.widget.RefreshResult
import com.gekkotron.nidoo.feature.widget.SendLimits
import com.gekkotron.nidoo.feature.widget.SendResult
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Bindings
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.CommandFailure
import com.gekkotron.nidoo.model.CommandResult
import com.gekkotron.nidoo.model.Device
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import com.gekkotron.nidoo.model.Hs
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.StateValue
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.source.EntitySource
import com.gekkotron.nidoo.transport.ManagedTransport
import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.TransportMode
import com.gekkotron.nidoo.transport.TransportSpec
import com.gekkotron.nidoo.transport.testing.FakeManagedTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinInstant

@OptIn(ExperimentalCoroutinesApi::class)
class HeadlessEntitiesTest {
    private val switchId = "sw1"
    private val configTopic = "homeassistant/switch/sw1/config"
    private val config = """{"command_topic":"sw/1/set","state_topic":"sw/1","unique_id":"$switchId","name":"Kettle"}"""
    private val profile = ConnectionProfile.Direct(LocalBroker("broker.test"))

    private class MemoryCache(var stored: Map<String, String> = emptyMap()) : EntityCache {
        var saves = 0
        override suspend fun load(key: String) = stored
        override suspend fun save(key: String, messages: Map<String, String>) {
            stored = messages
            saves++
        }
        override suspend fun clear() {
            stored = emptyMap()
        }
    }

    private class Harness(
        val entities: HeadlessEntities,
        val transports: MutableList<FakeManagedTransport>,
        val closedBeforeNext: MutableList<Boolean>,
        val cache: MemoryCache,
    )

    private fun TestScope.harness(
        state: ProfileState = ProfileState.Ready(profile),
        live: EntitySource? = null,
        cache: MemoryCache = MemoryCache(),
        hangOnClose: Boolean = false,
        log: (String) -> Unit = {},
        connect: (FakeManagedTransport) -> Unit = { t ->
            t.fake.retain(configTopic, config)
            t.fake.retain("sw/1", "ON")
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
        },
    ): Harness {
        val made = mutableListOf<FakeManagedTransport>()
        val closedBeforeNext = mutableListOf<Boolean>()
        val entities = HeadlessEntities(
            profile = { state },
            route = { RoutePreference.AUTO },
            installId = { "abcd-ef01-2345" },
            live = { live },
            foreground = { false },
            cache = cache,
            transports = { spec, _ ->
                made.lastOrNull()?.let { closedBeforeNext += it.closed }
                val transport = FakeManagedTransport(spec).also {
                    made += it
                    connect(it)
                }
                if (hangOnClose) HangingClose(transport) else transport
            },
            context = StandardTestDispatcher(testScheduler),
            log = log,
        )
        return Harness(entities, made, closedBeforeNext, cache)
    }

    @Test
    fun refresh_connects_reads_and_closes() = runTest {
        val h = harness()
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertEquals(StateValue.OnOff(true), result.states[switchId]?.value)
        assertTrue(result.complete)
        val transport = h.transports.single()
        assertTrue(transport.closed)
        assertTrue((transport.spec as TransportSpec.Direct).clientId.endsWith("-widget"))
    }

    @Test
    fun no_profile_is_not_configured_and_never_connects() = runTest {
        val h = harness(state = ProfileState.None)
        assertEquals(RefreshResult.Failed(Failure.NOT_CONFIGURED), h.entities.refresh(setOf(switchId)))
        assertTrue(h.transports.isEmpty())
    }

    @Test
    fun rejected_credentials_are_auth_failed() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Offline(LinkState.Offline.REJECTED)) })
        assertEquals(RefreshResult.Failed(Failure.AUTH_FAILED), h.entities.refresh(setOf(switchId)))
        assertTrue(h.transports.single().closed)
    }

    @Test
    fun silent_broker_is_offline_after_connect_budget() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Connecting) })
        assertEquals(RefreshResult.Failed(Failure.OFFLINE), h.entities.refresh(setOf(switchId)))
        assertTrue(h.transports.single().closed)
    }

    @Test
    fun foreground_source_is_used_without_a_new_connection() = runTest {
        val h = harness(live = FakeLiveSource(entity(switchId)))
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertEquals(StateValue.OnOff(true), result.states[switchId]?.value)
        assertTrue(h.transports.isEmpty())
    }

    @Test
    fun refresh_returns_the_sources_areas() = runTest {
        val areas = listOf(Area("salon", "Salon"))
        val h = harness(live = FakeLiveSource(entity(switchId), areas))
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertEquals(areas, result.areas)
    }

    @Test
    fun unsettled_session_never_overwrites_the_cache() = runTest {
        // Connected, but the broker replays nothing: only the cached (stale) house exists, so nothing may be saved.
        val cache = MemoryCache(mapOf(configTopic to config, "sw/1" to "OFF"))
        val h = harness(cache = cache, connect = { it.fake.setLink(LinkState.Connected(TransportMode.DIRECT)) })
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertEquals(false, result.complete)
        assertEquals(0, cache.saves)
    }

    @Test
    fun settled_session_saves_the_cache() = runTest {
        val h = harness()
        h.entities.refresh(setOf(switchId))
        assertEquals(1, h.cache.saves)
        assertEquals("ON", h.cache.stored["sw/1"])
    }

    @Test
    fun send_publishes_and_confirms_on_state_echo() = runTest {
        val h = harness(connect = { t ->
            t.fake.retain(configTopic, config)
            t.fake.retain("sw/1", "ON")
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
            // Echo each command back as the new state, like a real device.
            backgroundScope.launch {
                var seen = 0
                while (true) {
                    val new = t.fake.published.drop(seen)
                    seen += new.size
                    new.filter { it.topic == "sw/1/set" }.forEach { t.fake.deliver("sw/1", it.payloadString()) }
                    delay(50)
                }
            }
        })
        val result = h.entities.send(switchId, Command.TurnOff)
        assertTrue("$result", result is SendResult.Confirmed)
        assertEquals(StateValue.OnOff(false), (result as SendResult.Confirmed).state.value)
        assertTrue(h.transports.single().closed)
    }

    @Test
    fun send_without_echo_is_not_confirmed() = runTest {
        val h = harness()
        assertEquals(SendResult.NotConfirmed, h.entities.send(switchId, Command.TurnOff))
        assertEquals(listOf("sw/1/set" to "OFF"), h.transports.single().fake.publishedStrings())
    }

    @Test
    fun send_to_unknown_entity_is_not_confirmed() = runTest {
        val h = harness()
        assertEquals(SendResult.NotConfirmed, h.entities.send("nope", Command.TurnOff))
    }

    @Test
    fun sessions_never_overlap() = runTest {
        val h = harness()
        val a = async { h.entities.refresh(setOf(switchId)) }
        val b = async { h.entities.refresh(setOf(switchId)) }
        a.await()
        b.await()
        assertEquals(2, h.transports.size)
        assertEquals(listOf(true), h.closedBeforeNext)
    }

    @Test
    fun catalog_offline_falls_back_to_cache() = runTest {
        val cache = MemoryCache(mapOf(configTopic to config))
        val h = harness(cache = cache, connect = { it.fake.setLink(LinkState.Offline(LinkState.Offline.FAILED)) })
        val result = h.entities.catalog() as CatalogResult.Ok
        assertEquals(listOf(switchId), result.entities.map { it.uniqueId })
    }

    @Test
    fun catalog_without_profile_is_not_configured() = runTest {
        assertEquals(CatalogResult.Failed(Failure.NOT_CONFIGURED), harness(state = ProfileState.None).entities.catalog())
    }

    @Test
    fun a_button_press_is_confirmed_without_waiting_for_a_state() = runTest {
        val h = harness(connect = { t ->
            t.fake.retain("homeassistant/button/b1/config", """{"command_topic":"b/1/press","unique_id":"b1","name":"Bell"}""")
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
        })
        val result = h.entities.send("b1", Command.Press)
        assertTrue("$result", result is SendResult.Confirmed)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 8_000)
        assertEquals("b/1/press", h.transports.single().fake.publishedStrings().single().first)
    }

    @Test
    fun a_live_source_that_has_not_settled_is_not_complete() = runTest {
        // Connected but no replay yet: a missing id must not be declared removed.
        val live = com.gekkotron.nidoo.source.MqttDiscoverySource(com.gekkotron.nidoo.transport.testing.FakeMqttTransport(), backgroundScope)
        val h = harness(live = live)
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertEquals(false, result.complete)
        assertTrue(h.transports.isEmpty())
    }

    /** Zigbee2MQTT does not retain device states by default: the broker replays the config, never the state. */
    private fun TestScope.nonRetainedHarness(echo: Boolean, hangOnClose: Boolean = false) = harness(hangOnClose = hangOnClose, connect = { t ->
        t.fake.retain(configTopic, config)
        t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
        if (echo) {
            backgroundScope.launch {
                var seen = 0
                while (true) {
                    val new = t.fake.published.drop(seen)
                    seen += new.size
                    new.filter { it.topic == "sw/1/set" }.forEach { t.fake.deliver("sw/1", it.payloadString()) }
                    delay(50)
                }
            }
        }
    })

    @Test
    fun a_tap_publishes_right_after_connecting_not_once_discovery_settles() = runTest {
        // Zigbee2MQTT: no retained state, so waiting for discovery to settle cost seconds before the light switched.
        val h = nonRetainedHarness(echo = true)
        val result = h.entities.send(switchId, Command.TurnOn())
        assertTrue("$result", result is SendResult.Confirmed)
        assertEquals(StateValue.OnOff(true), (result as SendResult.Confirmed).state.value)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 200)
    }

    @Test
    fun a_tap_from_the_cache_publishes_at_once_and_confirms_on_the_echo() = runTest {
        // The usual widget session: the house comes from the cache, the broker's replay is still under way.
        val cache = MemoryCache(mapOf(configTopic to config, "sw/1" to "OFF"))
        val h = harness(cache = cache, connect = { t ->
            t.fake.retain(configTopic, config)
            t.fake.retain("sw/1", "OFF")
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
            backgroundScope.launch {
                var seen = 0
                while (true) {
                    val new = t.fake.published.drop(seen)
                    seen += new.size
                    new.filter { it.topic == "sw/1/set" }.forEach { t.fake.deliver("sw/1", it.payloadString()) }
                    delay(50)
                }
            }
        })
        val result = h.entities.send(switchId, Command.TurnOn())
        assertTrue("$result", result is SendResult.Confirmed)
        assertEquals(StateValue.OnOff(true), (result as SendResult.Confirmed).state.value)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 200)
    }

    @Test
    fun a_refresh_with_non_retained_states_returns_once_discovery_settles() = runTest {
        val h = nonRetainedHarness(echo = false)
        val result = h.entities.refresh(setOf(switchId)) as RefreshResult.Ok
        assertTrue(result.complete)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 5_000)
    }

    @Test
    fun the_log_names_the_route_each_session_connected_by() = runTest {
        // On the phone, AUTO picks direct or the gateway per session: which one is the first thing to know.
        val lines = mutableListOf<String>()
        val h = harness(log = { lines += it }, connect = { t ->
            t.fake.retain(configTopic, config)
            t.fake.retain("sw/1", "ON")
            t.fake.setLink(LinkState.Connected(TransportMode.GATEWAY))
        })
        h.entities.refresh(setOf(switchId))
        assertTrue("$lines", lines.any { it == "widget session: connected via GATEWAY" })
    }

    @Test
    fun a_send_the_source_refuses_logs_why_and_never_says_published() = runTest {
        // An entity whose availability topic has not been heard yet is refused before anything goes out.
        val withAvailability = """{"command_topic":"sw/1/set","state_topic":"sw/1","availability_topic":"bridge/state","unique_id":"$switchId","name":"Kettle"}"""
        val lines = mutableListOf<String>()
        val h = harness(log = { lines += it }, connect = { t ->
            t.fake.retain(configTopic, withAvailability)
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
        })
        val result = h.entities.send(switchId, Command.TurnOn())
        assertEquals(SendResult.NotConfirmed, result)
        assertTrue("$lines", lines.any { it.startsWith("widget send $switchId: rejected (unavailable)") })
        assertTrue("$lines", lines.none { "published" in it })
    }

    @Test
    fun a_session_logs_when_its_first_live_state_arrived() = runTest {
        // A session that hears no state topic at all is the bug to catch on the phone; one that hears them late too.
        val lines = mutableListOf<String>()
        val h = harness(log = { lines += it })
        h.entities.refresh(setOf(switchId))
        assertTrue("$lines", lines.any { it.matches(Regex("widget session: first live state \\+\\d+ms")) })
    }

    @Test
    fun a_session_that_heard_no_state_says_so() = runTest {
        val lines = mutableListOf<String>()
        val h = harness(log = { lines += it }, connect = { t ->
            t.fake.retain(configTopic, config)
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
        })
        h.entities.refresh(setOf(switchId))
        assertTrue("$lines", lines.any { it == "widget session: no live state" })
    }

    @Test
    fun a_refresh_logs_how_many_tiles_got_a_live_state() = runTest {
        val lines = mutableListOf<String>()
        val h = harness(log = { lines += it })
        h.entities.refresh(setOf(switchId, "missing"))
        assertTrue("$lines", lines.any { it.startsWith("widget refresh: 1/2 live, settled") })
    }

    private val tap = SendLimits(sendBy = 5.seconds, total = 8.seconds)

    @Test
    fun a_tap_waits_to_hear_the_entity_is_available_before_publishing() = runTest {
        // Zigbee2MQTT: every entity's availability is the retained bridge/state, replayed a moment after connecting.
        // Sent before it, the tap was refused as "unavailable" on the phone and nothing went out.
        val withAvailability = """{"command_topic":"sw/1/set","state_topic":"sw/1","availability_topic":"bridge/state","unique_id":"$switchId","name":"Kettle"}"""
        val h = harness(connect = { t ->
            t.fake.retain(configTopic, withAvailability)
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
            backgroundScope.launch {
                delay(300)
                t.fake.deliver("bridge/state", "online", retain = true)
                var seen = 0
                while (true) {
                    val new = t.fake.published.drop(seen)
                    seen += new.size
                    new.filter { it.topic == "sw/1/set" }.forEach { t.fake.deliver("sw/1", it.payloadString()) }
                    delay(50)
                }
            }
        })
        val result = h.entities.send(switchId, Command.TurnOn(), tap)
        assertTrue("$result", result is SendResult.Confirmed)
    }


    @Test
    fun a_limited_send_that_cannot_connect_in_time_is_not_sent() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Connecting) })
        assertEquals(SendResult.NotSent, h.entities.send(switchId, Command.TurnOff, tap))
        assertTrue(h.transports.single().closed)
        assertTrue(h.transports.single().fake.published.isEmpty())
        assertEquals(5_000, testScheduler.currentTime)
    }

    @Test
    fun a_limited_send_to_an_entity_not_seen_by_the_deadline_is_not_sent() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Connected(TransportMode.DIRECT)) })
        assertEquals(SendResult.NotSent, h.entities.send(switchId, Command.TurnOff, tap))
        assertTrue(h.transports.single().fake.published.isEmpty())
        assertEquals(5_000, testScheduler.currentTime)
    }

    @Test
    fun a_limited_send_that_published_without_an_echo_in_time_is_sent() = runTest {
        val h = nonRetainedHarness(echo = false)
        // Shorter than the source's own wait for an answer, which would settle it as "not confirmed".
        assertEquals(SendResult.Sent, h.entities.send(switchId, Command.TurnOn(), SendLimits(sendBy = 1.seconds, total = 2.seconds)))
        assertEquals(1, h.transports.single().fake.published.size)
        assertTrue(h.transports.single().closed)
        // The wait ends one close budget (1 s) before the total, so closing fits inside it.
        assertEquals(1_000, testScheduler.currentTime)
    }

    @Test
    fun a_limited_send_with_an_echo_is_confirmed() = runTest {
        val result = nonRetainedHarness(echo = true).entities.send(switchId, Command.TurnOn(), tap)
        assertTrue("$result", result is SendResult.Confirmed)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 200)
    }

    @Test
    fun rejected_credentials_stay_auth_failed_under_limits() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Offline(LinkState.Offline.REJECTED)) })
        assertEquals(SendResult.Failed(Failure.AUTH_FAILED), h.entities.send(switchId, Command.TurnOff, tap))
    }

    @Test
    fun an_unlimited_send_to_a_silent_broker_is_offline_as_before() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Connecting) })
        assertEquals(SendResult.Failed(Failure.OFFLINE), h.entities.send(switchId, Command.TurnOff))
        assertEquals(10_000, testScheduler.currentTime)
    }

    @Test
    fun a_live_source_confirms_under_the_limits() = runTest {
        val h = harness(live = FakeLiveSource(entity(switchId)))
        val result = h.entities.send(switchId, Command.TurnOff, tap)
        assertTrue("$result", result is SendResult.Confirmed)
        assertTrue(h.transports.isEmpty())
    }

    @Test
    fun the_hook_runs_once_before_the_publish() = runTest {
        val h = nonRetainedHarness(echo = true)
        val publishedAtHook = mutableListOf<Int>()
        val result = h.entities.send(switchId, Command.TurnOn(), tap) { publishedAtHook += h.transports.single().fake.published.size }
        assertTrue("$result", result is SendResult.Confirmed)
        assertEquals(listOf(0), publishedAtHook)
        assertEquals(1, h.transports.single().fake.published.size)
    }

    @Test
    fun the_hook_never_runs_when_nothing_could_go_out() = runTest {
        val h = harness(connect = { it.fake.setLink(LinkState.Connecting) })
        var hooked = 0
        assertEquals(SendResult.NotSent, h.entities.send(switchId, Command.TurnOff, tap) { hooked++ })
        assertEquals(0, hooked)
    }

    @Test
    fun a_send_given_up_during_the_hook_is_not_sent_and_publishes_nothing() = runTest {
        // The hook (storing that the backup is dropped) outlasts the deadline: the try gives up, so the caller re-queues it.
        val h = nonRetainedHarness(echo = true)
        val result = h.entities.send(switchId, Command.TurnOn(), SendLimits(sendBy = 1.seconds, total = 2.seconds)) { delay(1_500) }
        assertEquals(SendResult.NotSent, result)
        assertTrue(h.transports.single().fake.published.isEmpty())
    }

    @Test
    fun an_unlimited_send_runs_the_hook_before_the_publish() = runTest {
        val h = nonRetainedHarness(echo = true)
        val publishedAtHook = mutableListOf<Int>()
        h.entities.send(switchId, Command.TurnOn()) { publishedAtHook += h.transports.single().fake.published.size }
        assertEquals(listOf(0), publishedAtHook)
    }

    private fun led(ui: UiOverride) = Entity(
        "led", null, "Strip", Kind.LIGHT, null, null, null,
        Capabilities(brightness = true, colorModes = setOf("xy"), effects = listOf("solid", "breathe")), NoBindings, ui = ui,
    )

    @Test
    fun turning_a_light_on_sends_its_on_preset_and_effect() = runTest {
        val live = FakeLiveSource(led(UiOverride(lightOnPreset = "warm", lightOnEffect = "solid")))
        val h = harness(live = live)
        h.entities.send("led", Command.TurnOn(), tap)
        assertEquals(listOf(Command.TurnOn(brightness = 200, color = Hs(30.0, 0.3), effect = "solid")), live.sent)
    }

    @Test
    fun turning_a_light_on_without_an_on_preset_stays_a_bare_on() = runTest {
        val live = FakeLiveSource(led(UiOverride()))
        val h = harness(live = live)
        h.entities.send("led", Command.TurnOn(), tap)
        assertEquals(listOf(Command.TurnOn()), live.sent)
    }

    @Test
    fun a_turn_on_that_already_says_what_to_do_is_sent_as_is() = runTest {
        val live = FakeLiveSource(led(UiOverride(lightOnEffect = "solid")))
        val h = harness(live = live)
        h.entities.send("led", Command.TurnOn(brightness = 40), tap)
        h.entities.send("led", Command.TurnOff, tap)
        assertEquals(listOf(Command.TurnOn(brightness = 40), Command.TurnOff), live.sent)
    }

    private val ledTopic = "homeassistant/light/led/config"
    private val ledConfig =
        """{"schema":"json","command_topic":"led/set","state_topic":"led","unique_id":"led","name":"Strip","brightness":true,""" +
            """"supported_color_modes":["xy"],"effect":true,"effect_list":["solid","breathe"]}"""

    /** A light whose config the broker replays at once; its `nidoo/ui/led` override, if any, lands [overrideAfter] later. */
    private fun TestScope.ledHarness(cache: MemoryCache = MemoryCache(), override: String? = null, overrideAfter: Long = 300) =
        harness(cache = cache, connect = { t ->
            t.fake.retain(ledTopic, ledConfig)
            t.fake.setLink(LinkState.Connected(TransportMode.GATEWAY))
            // Its own retained topic: the broker does not promise to replay it before the config.
            if (override != null) backgroundScope.launch {
                delay(overrideAfter)
                t.fake.deliver("nidoo/ui/led", override, retain = true)
            }
        })

    /** Sends a bare on to the light; returns the payload published to it and when the publish was claimed. */
    private suspend fun TestScope.tapLed(h: Harness): Pair<String, Long> {
        var claimedAt = -1L
        h.entities.send("led", Command.TurnOn(), tap) { claimedAt = testScheduler.currentTime }
        return h.transports.single().fake.publishedStrings().single { it.first == "led/set" }.second to claimedAt
    }

    @Test
    fun a_cold_tap_waits_for_the_lights_saved_effect_that_lands_after_its_config() = runTest {
        val h = ledHarness(override = """{"lightOnEffect":"solid"}""")
        val (payload, claimedAt) = tapLed(h)
        assertTrue(payload, """"effect":"solid"""" in payload)
        assertTrue("claimed at $claimedAt ms", claimedAt in 300..1_000)
    }

    @Test
    fun a_cold_tap_on_a_light_with_nothing_saved_still_goes_out_as_a_bare_on_within_a_second() = runTest {
        val h = ledHarness()
        val (payload, claimedAt) = tapLed(h)
        assertTrue(payload, "effect" !in payload && "brightness" !in payload)
        assertTrue("claimed at $claimedAt ms", claimedAt in 0..1_000)
    }

    @Test
    fun a_tap_on_a_cached_light_with_nothing_saved_publishes_at_once() = runTest {
        // The cache already says what the light keeps saved (nothing): no reason to wait for the broker's replay.
        val h = ledHarness(cache = MemoryCache(mapOf(ledTopic to ledConfig)))
        val (payload, claimedAt) = tapLed(h)
        assertTrue(payload, "effect" !in payload)
        assertTrue("claimed at $claimedAt ms", claimedAt < 200)
    }

    @Test
    fun turning_a_switch_on_ignores_light_presets() = runTest {
        val live = FakeLiveSource(entity(switchId).copy(ui = UiOverride(lightOnEffect = "solid")))
        val h = harness(live = live)
        h.entities.send(switchId, Command.TurnOn(), tap)
        assertEquals(listOf(Command.TurnOn()), live.sent)
    }

    @Test
    fun a_live_send_runs_the_hook() = runTest {
        val h = harness(live = FakeLiveSource(entity(switchId)))
        var hooked = 0
        h.entities.send(switchId, Command.TurnOff, tap) { hooked++ }
        assertEquals(1, hooked)
    }

    @Test
    fun a_live_source_that_hangs_after_the_publish_is_sent_by_the_total() = runTest {
        val h = harness(live = FakeLiveSource(entity(switchId), send = { awaitCancellation() }))
        assertEquals(SendResult.Sent, h.entities.send(switchId, Command.TurnOff, tap))
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime <= tap.total.inWholeMilliseconds)
    }

    @Test
    fun a_hanging_close_never_holds_a_limited_send_past_its_total() = runTest {
        val h = harness(hangOnClose = true, connect = { it.fake.setLink(LinkState.Connecting) })
        assertEquals(SendResult.NotSent, h.entities.send(switchId, Command.TurnOff, tap))
        assertTrue(h.transports.single().closed)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime <= tap.total.inWholeMilliseconds)
    }

    @Test
    fun a_hanging_close_after_a_publish_still_ends_by_the_total() = runTest {
        val h = nonRetainedHarness(echo = false, hangOnClose = true)
        // Shorter than the source's own wait for an answer: the limits, not the source, end this send.
        val limits = SendLimits(sendBy = 1.seconds, total = 3.seconds)
        assertEquals(SendResult.Sent, h.entities.send(switchId, Command.TurnOn(), limits))
        assertEquals(limits.total.inWholeMilliseconds, testScheduler.currentTime)
    }

    @Test
    fun a_hanging_close_does_not_hide_a_confirmation() = runTest {
        val result = nonRetainedHarness(echo = true, hangOnClose = true).entities.send(switchId, Command.TurnOn(), tap)
        assertTrue("$result", result is SendResult.Confirmed)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime <= 1_200)
    }

    @Test
    fun a_hanging_close_after_a_refresh_is_cut() = runTest {
        val h = harness(hangOnClose = true)
        assertTrue(h.entities.refresh(setOf(switchId)) is RefreshResult.Ok)
        assertTrue(h.transports.single().closed)
    }

    @Test
    fun a_claimed_send_is_never_reported_not_sent() = runTest {
        // The entity shows up exactly when the deadline falls: whichever side wins, "not sent" and a publish never go together.
        val h = harness(connect = { t ->
            t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
            backgroundScope.launch {
                delay(5_000)
                t.fake.deliver(configTopic, config)
            }
        })
        val result = h.entities.send(switchId, Command.TurnOff, tap)
        val published = h.transports.single().fake.published.size
        if (result == SendResult.NotSent) assertEquals(0, published) else assertEquals(1, published)
    }

    @Test
    fun a_send_preempts_a_running_refresh() = runTest {
        val h = nonRetainedHarness(echo = true) // the refresh takes seconds to settle
        val refresh = async { h.entities.refresh(setOf(switchId)) }
        runCurrent() // the refresh holds the session
        val send = async { h.entities.send(switchId, Command.TurnOn()) }
        assertEquals(RefreshResult.Preempted, refresh.await())
        val sent = send.await()
        assertTrue("$sent", sent is SendResult.Confirmed)
        // The refresh's connection was closed before the send's opened.
        assertEquals(listOf(true), h.closedBeforeNext)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 200)
    }

    @Test
    fun a_preempted_refresh_never_saves_the_cache() = runTest {
        val h = nonRetainedHarness(echo = false)
        val refresh = async { h.entities.refresh(setOf(switchId)) }
        runCurrent()
        val send = async { h.entities.send(switchId, Command.TurnOn(), SendLimits(sendBy = 1.seconds, total = 2.seconds)) }
        assertEquals(RefreshResult.Preempted, refresh.await())
        send.await()
        assertEquals(0, h.cache.saves)
    }

    @Test
    fun a_send_never_preempts_another_send() = runTest {
        val h = nonRetainedHarness(echo = true)
        val first = async { h.entities.send(switchId, Command.TurnOn()) }
        runCurrent()
        val second = async { h.entities.send(switchId, Command.TurnOff) }
        assertTrue(first.await() is SendResult.Confirmed)
        assertTrue(second.await() is SendResult.Confirmed)
        assertEquals(listOf("ON", "OFF"), h.transports.flatMap { it.fake.publishedStrings() }.map { it.second })
        assertEquals(listOf(true), h.closedBeforeNext)
    }

    @Test
    fun cancelling_the_caller_of_a_refresh_still_cancels_it() = runTest {
        val h = nonRetainedHarness(echo = false)
        val job = launch { h.entities.refresh(setOf(switchId)) }
        runCurrent()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(h.transports.single().closed)
    }

    @Test
    fun a_cancellation_inside_the_session_that_no_send_caused_is_a_failure_not_a_takeover() = runTest {
        val h = harness(connect = { throw CancellationException("not a takeover") })
        assertEquals(RefreshResult.Failed(Failure.OFFLINE), h.entities.refresh(setOf(switchId)))
    }

    @Test
    fun a_send_preempts_a_running_refresh_and_the_one_queued_behind_it() = runTest {
        // The periodic refresh runs, the refresh button queued a second one, then a tile is tapped.
        val h = nonRetainedHarness(echo = true)
        val running = async { h.entities.refresh(setOf(switchId)) }
        runCurrent()
        val queued = async { h.entities.refresh(setOf(switchId)) }
        runCurrent()
        val send = async { h.entities.send(switchId, Command.TurnOn()) }
        assertEquals(RefreshResult.Preempted, running.await())
        assertEquals(RefreshResult.Preempted, queued.await())
        assertTrue(send.await() is SendResult.Confirmed)
        assertTrue("took ${testScheduler.currentTime} ms", testScheduler.currentTime < 200)
    }

    @Test
    fun on_real_threads_not_sent_and_a_publish_never_go_together() {
        // The entity shows up around the deadline, on real threads, so the claim and the give-up genuinely race.
        repeat(200) { round ->
            val made = mutableListOf<FakeManagedTransport>()
            val entities = HeadlessEntities(
                profile = { ProfileState.Ready(profile) },
                route = { RoutePreference.AUTO },
                installId = { "abcd-ef01-2345" },
                live = { null },
                foreground = { false },
                cache = MemoryCache(),
                closeBudget = 10.milliseconds,
                transports = { spec, scope ->
                    FakeManagedTransport(spec).also { t ->
                        made += t
                        t.fake.setLink(LinkState.Connected(TransportMode.DIRECT))
                        scope.launch {
                            delay(18L + round % 5)
                            t.fake.deliver(configTopic, config)
                        }
                    }
                },
            )
            val result = kotlinx.coroutines.runBlocking {
                entities.send(switchId, Command.TurnOff, SendLimits(sendBy = 20.milliseconds, total = 60.milliseconds))
            }
            val published = made.single().fake.published.size
            if (result == SendResult.NotSent) assertEquals("round $round", 0, published) else assertEquals("round $round: $result", 1, published)
        }
    }

    private object NoBindings : Bindings

    private fun entity(id: String) = Entity(id, null, "Kettle", Kind.SWITCH, null, null, null, Capabilities(), NoBindings)

    /** A transport whose close() records the call, then never returns. */
    private class HangingClose(private val inner: FakeManagedTransport) : ManagedTransport by inner {
        override suspend fun close() {
            inner.close()
            awaitCancellation()
        }
    }

    /** A connected foreground source holding one switch that is on. */
    private class FakeLiveSource(
        entity: Entity,
        areaList: List<Area> = emptyList(),
        private val send: suspend () -> CommandResult = { CommandResult.Accepted },
    ) : EntitySource {
        override val link: StateFlow<LinkState> = MutableStateFlow(LinkState.Connected(TransportMode.DIRECT))
        override val entities: StateFlow<Map<String, Entity>> = MutableStateFlow(mapOf(entity.uniqueId to entity))
        override val devices: StateFlow<Map<String, Device>> = MutableStateFlow(emptyMap())
        override val areas: StateFlow<List<Area>> = MutableStateFlow(areaList)
        override val commandFailures: SharedFlow<CommandFailure> = MutableSharedFlow()
        private val states = mapOf(entity.uniqueId to EntityState(entity.uniqueId, StateValue.OnOff(true), lastUpdate = Instant.EPOCH.toKotlinInstant()))
        override fun states(): Flow<Map<String, EntityState>> = flowOf(states)
        val sent = mutableListOf<Command>()
        override suspend fun send(uniqueId: String, command: Command): CommandResult {
            sent += command
            return send()
        }
        override suspend fun setOverride(uniqueId: String, override: UiOverride) {}
        override suspend fun setAreas(areas: List<Area>) {}
    }
}