package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.TileIcon
import com.gekkotron.nidoo.feature.widget.model.TileStatus
import com.gekkotron.nidoo.feature.widget.model.TileValue
import com.gekkotron.nidoo.model.AlarmMode
import com.gekkotron.nidoo.model.AlarmState
import com.gekkotron.nidoo.model.Bindings
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.CodeFormat
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.StateValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.time.toKotlinInstant

class TileMapperTest {
    private object NoBindings : Bindings

    private fun entity(id: String, kind: Kind, unit: String? = null, deviceClass: String? = null, caps: Capabilities = Capabilities(), name: String = "Lamp") =
        Entity(id, null, name, kind, deviceClass, unit, null, caps, NoBindings)

    private val t0 = Instant.ofEpochMilli(1_000_000)

    @Test
    fun light_with_brightness_maps_percent() {
        val tile = TileMapper.map(entity("l", Kind.LIGHT), EntityState("l", StateValue.Light(true, 128), lastUpdate = t0.toKotlinInstant()), null, historyEnabled = false, complete = true)!!
        assertEquals(TileValue.Light(true, 50), tile.value)
        assertEquals(TileIcon.LIGHT, tile.icon)
        assertEquals(1_000_000L, tile.updatedAt)
    }

    @Test
    fun temperature_sensor_gets_temperature_icon() {
        val tile = TileMapper.map(
            entity("t", Kind.SENSOR, unit = "°C", deviceClass = "temperature"),
            EntityState("t", StateValue.Numeric(21.4), lastUpdate = t0.toKotlinInstant()), null, false, true,
        )!!
        assertEquals(TileValue.Measure(21.4, "°C"), tile.value)
        assertEquals(TileIcon.TEMPERATURE, tile.icon)
    }

    @Test
    fun stale_cached_state_keeps_previous_updatedAt() {
        val prev = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true)
        val tile = TileMapper.map(
            entity("s", Kind.SWITCH),
            EntityState("s", StateValue.OnOff(false), lastUpdate = t0.plusSeconds(60).toKotlinInstant(), stale = true), prev, false, true,
        )!!
        assertEquals(1_000_000L, tile.updatedAt)
    }

    @Test
    fun climate_remembers_last_non_off_mode() {
        val caps = Capabilities(hvacModes = listOf("off", "heat", "cool"))
        val on = TileMapper.map(entity("c", Kind.CLIMATE, caps = caps), EntityState("c", StateValue.Climate("cool", 22.0, 21.0), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        val off = TileMapper.map(entity("c", Kind.CLIMATE, caps = caps), EntityState("c", StateValue.Climate("off", 22.0, 21.0), lastUpdate = t0.toKotlinInstant()), on, false, true)!!
        assertEquals("cool", off.lastOnMode)
        assertEquals(listOf("off", "heat", "cool"), off.hvacModes)
    }

    @Test
    fun alarm_copies_code_requirements() {
        val caps = Capabilities(alarmModes = setOf(AlarmMode.AWAY), codeDisarmRequired = true, codeFormat = CodeFormat.TEXT)
        val tile = TileMapper.map(
            entity("a", Kind.ALARM_PANEL, caps = caps),
            EntityState("a", StateValue.Alarm(AlarmState.ARMED_AWAY), lastUpdate = t0.toKotlinInstant()), null, false, true,
        )!!
        assertTrue(tile.codeDisarmRequired)
        assertEquals(CodeFormat.TEXT, tile.codeFormat)
        assertEquals(setOf(AlarmMode.AWAY), tile.alarmModes)
    }

    @Test
    fun missing_entity_is_removed_only_after_repeated_complete_discoveries() {
        val prev = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        val once = TileMapper.map(null, null, prev, false, complete = true)!!
        assertEquals(prev.copy(missingCount = 1), once)
        val twice = TileMapper.map(null, null, once, false, complete = true)!!
        assertEquals(TileStatus.OK, twice.status)
        val thrice = TileMapper.map(null, null, twice, false, complete = true)!!
        assertEquals(TileStatus.REMOVED, thrice.status)
        assertEquals(thrice, TileMapper.map(null, null, thrice, false, complete = true))
    }

    @Test
    fun seeing_the_entity_again_resets_the_miss_count() {
        val prev = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        val missed = TileMapper.map(null, null, TileMapper.map(null, null, prev, false, complete = true), false, complete = true)!!
        val back = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), missed, false, true)!!
        assertEquals(0, back.missingCount)
        assertEquals(TileStatus.OK, TileMapper.map(null, null, back, false, complete = true)!!.status)
    }

    @Test
    fun incomplete_discovery_does_not_count_a_miss() {
        val prev = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        val once = TileMapper.map(null, null, prev, false, complete = true)!!
        assertEquals(once, TileMapper.map(null, null, once, false, complete = false))
    }

    @Test
    fun missing_entity_after_incomplete_discovery_keeps_previous() {
        val prev = TileMapper.map(entity("s", Kind.SWITCH), EntityState("s", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true)
        assertEquals(prev, TileMapper.map(null, null, prev, false, complete = false))
    }

    @Test
    fun never_seen_entity_maps_to_null() {
        assertNull(TileMapper.map(null, null, null, false, complete = true))
    }

    @Test
    fun unknown_state_is_none_and_entity_name_is_used() {
        // The source already folds the override name into Entity.name.
        val tile = TileMapper.map(entity("s", Kind.SWITCH, name = "Kettle"), null, null, false, true)!!
        assertEquals(TileValue.None, tile.value)
        assertEquals("Kettle", tile.name)
    }

    @Test
    fun binary_sensor_is_contact() {
        val tile = TileMapper.map(
            entity("d", Kind.BINARY_SENSOR, deviceClass = "door"),
            EntityState("d", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, false, true,
        )!!
        assertEquals(TileValue.Contact("door", true), tile.value)
    }

    @Test
    fun history_needs_both_enabled_and_a_ref() {
        // A SWITCH is a non-charted kind, so HistoryRefs finds no ref even when history is enabled.
        val tile = TileMapper.map(entity("sw", Kind.SWITCH), EntityState("sw", StateValue.OnOff(true), lastUpdate = t0.toKotlinInstant()), null, historyEnabled = true, complete = true)!!
        assertEquals(false, tile.historyAvailable)
    }

    @Test
    fun a_partial_discovery_never_drops_a_code_requirement() {
        // The cached alarm config has its code redacted, so before the live config replays the entity says "no code".
        val live = Capabilities(alarmModes = setOf(AlarmMode.AWAY), codeArmRequired = true, codeDisarmRequired = true, codeFormat = CodeFormat.TEXT)
        val state = EntityState("a", StateValue.Alarm(AlarmState.ARMED_AWAY), lastUpdate = t0.toKotlinInstant())
        val prev = TileMapper.map(entity("a", Kind.ALARM_PANEL, caps = live), state, null, false, complete = true)
        val cachedOnly = entity("a", Kind.ALARM_PANEL, caps = Capabilities(alarmModes = setOf(AlarmMode.AWAY)))
        val partial = TileMapper.map(cachedOnly, state, prev, false, complete = false)!!
        assertTrue(partial.codeArmRequired)
        assertTrue(partial.codeDisarmRequired)
        assertEquals(CodeFormat.TEXT, partial.codeFormat)
        // Once discovery settled, the live config is the truth.
        val settled = TileMapper.map(cachedOnly, state, prev, false, complete = true)!!
        assertEquals(false, settled.codeDisarmRequired)
    }

    private val player = entity("m", Kind.MEDIA_PLAYER, name = "Music", caps = Capabilities(mediaFeatures = listOf("play", "pause")))

    private fun media(state: String, title: String?) =
        StateValue.MediaPlayer(state, title, "Band", null, null, "#3d2466", 200.0, 10.0, null)

    @Test
    fun media_player_tile_shows_the_title_and_whether_it_plays() {
        val playing = TileMapper.map(player, EntityState("m", media("playing", "Song"), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        assertEquals(TileValue.Media("Song", playing = true), playing.value)
        val paused = TileMapper.map(player, EntityState("m", media("paused", "Song"), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        assertEquals(TileValue.Media("Song", playing = false), paused.value)
    }

    @Test
    fun idle_media_tile_shows_nothing() {
        val idle = StateValue.MediaPlayer("idle", null, null, null, null, null, null, null, null)
        assertEquals(TileValue.None, TileMapper.map(player, EntityState("m", idle, lastUpdate = t0.toKotlinInstant()), null, false, true)!!.value)
    }

    @Test
    fun media_tile_icon_is_media() {
        assertEquals(TileIcon.MEDIA, TileMapper.map(player, EntityState("m", media("playing", "Song")), null, false, true)!!.icon)
    }

    private val sensor = entity("t", Kind.SENSOR, unit = "°C", deviceClass = "temperature")
    private val shown = TileMapper.map(sensor, EntityState("t", StateValue.Numeric(21.5), lastUpdate = Instant.ofEpochMilli(500).toKotlinInstant()), null, false, true)!!

    @Test
    fun unknown_state_keeps_the_previous_value_and_time() {
        val tile = TileMapper.map(sensor, EntityState("t", StateValue.Unknown), shown, historyEnabled = false, complete = true)!!
        assertEquals(TileValue.Measure(21.5, "°C"), tile.value)
        assertEquals(500L, tile.updatedAt)
    }

    @Test
    fun missing_state_keeps_the_previous_value() {
        assertEquals(TileValue.Measure(21.5, "°C"), TileMapper.map(sensor, null, shown, false, true)!!.value)
    }

    @Test
    fun unsupported_state_still_shows_none() {
        assertEquals(TileValue.None, TileMapper.map(sensor, EntityState("t", StateValue.Unsupported), shown, false, true)!!.value)
    }

    @Test
    fun idle_media_player_still_shows_none_over_a_previous_title() {
        val playing = TileMapper.map(player, EntityState("m", media("playing", "Song"), lastUpdate = t0.toKotlinInstant()), null, false, true)!!
        assertEquals(TileValue.None, TileMapper.map(player, EntityState("m", media("idle", null), lastUpdate = t0.toKotlinInstant()), playing, false, true)!!.value)
    }

    @Test
    fun unknown_state_with_a_none_previous_is_none() {
        val empty = TileMapper.map(sensor, null, null, false, true)!!
        assertEquals(TileValue.None, TileMapper.map(sensor, EntityState("t", StateValue.Unknown), empty, false, true)!!.value)
    }

    @Test
    fun availability_comes_from_the_new_state_when_the_value_is_kept() {
        val tile = TileMapper.map(sensor, EntityState("t", StateValue.Unknown, available = false), shown, false, true)!!
        assertEquals(false, tile.available)
        assertEquals(TileValue.Measure(21.5, "°C"), tile.value)
    }

    private val tapped = shown.copy(status = TileStatus.PENDING, pendingSince = 900)

    @Test
    fun a_pending_tile_that_hears_nothing_is_failed_with_its_value() {
        val tile = TileMapper.map(sensor, EntityState("t", StateValue.Unknown), tapped, false, true)!!
        assertEquals(TileStatus.FAILED, tile.status)
        assertNull(tile.pendingSince)
        assertEquals(TileValue.Measure(21.5, "°C"), tile.value)
    }

    @Test
    fun a_pending_tile_with_no_state_is_failed() {
        assertEquals(TileStatus.FAILED, TileMapper.map(sensor, null, tapped, false, true)!!.status)
    }

    @Test
    fun a_pending_tile_with_only_a_cached_state_is_failed() {
        val cached = EntityState("t", StateValue.Numeric(21.5), lastUpdate = Instant.ofEpochMilli(500).toKotlinInstant(), stale = true)
        assertEquals(TileStatus.FAILED, TileMapper.map(sensor, cached, tapped, false, true)!!.status)
    }

    @Test
    fun a_pending_tile_that_hears_the_house_is_ok() {
        val live = EntityState("t", StateValue.Numeric(22.0), lastUpdate = Instant.ofEpochMilli(2_000).toKotlinInstant())
        val tile = TileMapper.map(sensor, live, tapped, false, true)!!
        assertEquals(TileStatus.OK, tile.status)
        assertEquals(TileValue.Measure(22.0, "°C"), tile.value)
    }

    @Test
    fun a_failed_tile_keeps_its_mark_until_the_house_is_heard() {
        val failed = shown.copy(status = TileStatus.FAILED)
        assertEquals(TileStatus.FAILED, TileMapper.map(sensor, EntityState("t", StateValue.Unknown), failed, false, true)!!.status)
        val live = EntityState("t", StateValue.Numeric(21.5), lastUpdate = Instant.ofEpochMilli(2_000).toKotlinInstant())
        assertEquals(TileStatus.OK, TileMapper.map(sensor, live, failed, false, true)!!.status)
    }

    @Test
    fun an_untapped_tile_that_hears_nothing_stays_ok() {
        assertEquals(TileStatus.OK, TileMapper.map(sensor, EntityState("t", StateValue.Unknown), shown, false, true)!!.status)
    }
}
