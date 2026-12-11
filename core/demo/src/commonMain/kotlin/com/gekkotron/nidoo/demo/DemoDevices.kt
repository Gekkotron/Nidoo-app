package com.gekkotron.nidoo.demo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.roundToInt

internal fun DemoHouse.light(id: String, device: String, area: String, topic: String, on: Boolean, brightness: Int) {
    config("light", id, device, null, area) {
        put("schema", "json")
        put("brightness", true)
        put("brightness_scale", 255)
        put("state_topic", topic)
        put("command_topic", "$topic/set")
    }
    doc(topic, obj("state" to onOff(on), "brightness" to brightness))
    echo("$topic/set", topic) { p -> runCatching { Json.parseToJsonElement(p).jsonObject }.getOrNull() }
}

/** A colour bulb: JSON light with brightness and xy colour, off at start. */
internal fun DemoHouse.rgbLight(id: String, device: String, area: String, topic: String) {
    config("light", id, device, null, area) {
        put("schema", "json")
        put("brightness", true)
        put("brightness_scale", 255)
        putJsonArray("supported_color_modes") { add("xy") }
        put("state_topic", topic)
        put("command_topic", "$topic/set")
    }
    doc(
        topic,
        buildJsonObject {
            put("state", "OFF")
            put("brightness", 200)
            put("color", buildJsonObject { put("x", 0.45); put("y", 0.41) })
        },
    )
    echo("$topic/set", topic) { p -> runCatching { Json.parseToJsonElement(p).jsonObject }.getOrNull() }
}

/** An on/off-only light. */
internal fun DemoHouse.plainLight(id: String, device: String, area: String, topic: String) {
    config("light", id, device, null, area) {
        put("schema", "json")
        put("state_topic", topic)
        put("command_topic", "$topic/set")
    }
    doc(topic, obj("state" to "OFF"))
    echo("$topic/set", topic) { p -> runCatching { Json.parseToJsonElement(p).jsonObject }.getOrNull() }
}

/** An addressable strip: a JSON light with effects and xy colour, plus speed and intensity numbers on the same device. */
internal fun DemoHouse.ledStrip(id: String, device: String, area: String, topic: String) {
    val effects = listOf("solid", "breathe", "rainbow", "candle")
    config("light", id, device, null, area) {
        put("schema", "json")
        put("brightness", true)
        put("brightness_scale", 255)
        putJsonArray("supported_color_modes") { add("xy") }
        put("effect", true)
        putJsonArray("effect_list") { effects.forEach { add(it) } }
        put("state_topic", topic)
        put("command_topic", "$topic/set")
    }
    for ((field, label) in listOf("effect_speed" to "Effect speed", "effect_intensity" to "Effect intensity")) {
        config("number", "${id}_$field", device, label, area) {
            put("state_topic", topic)
            put("value_template", "{{ value_json.$field }}")
            put("command_topic", "$topic/set/$field")
            put("min", 0)
            put("max", 255)
            put("step", 1)
        }
        echo("$topic/set/$field", topic) { p -> p.toDoubleOrNull()?.let { obj(field to it.roundToInt().coerceIn(0, 255)) } }
    }
    doc(
        topic,
        buildJsonObject {
            put("state", "ON")
            put("brightness", 160)
            put("effect", "rainbow")
            put("color", buildJsonObject { put("x", 0.196); put("y", 0.203) })
            put("effect_speed", 128)
            put("effect_intensity", 128)
        },
    )
    echo("$topic/set", topic) { p -> runCatching { Json.parseToJsonElement(p).jsonObject }.getOrNull() }
}

internal fun DemoHouse.switch(id: String, device: String, area: String, topic: String, on: Boolean, available: Boolean) {
    config("switch", id, device, null, area) {
        put("state_topic", topic)
        put("value_template", "{{ value_json.state }}")
        put("command_topic", "$topic/set")
        if (!available) put("availability_topic", "$topic/availability")
    }
    doc(topic, obj("state" to onOff(on)))
    if (!available) extras += DemoMessage("$topic/availability", "offline")
    echo("$topic/set", topic) { p -> if (p == "ON" || p == "OFF") obj("state" to p) else null }
}

/** [position] false: a shutter that only reports open or closed (room groups demo, spec §9). */
internal fun DemoHouse.cover(id: String, device: String, area: String, topic: String, position: Boolean = true) {
    config("cover", id, device, null, area) {
        put("device_class", "shutter")
        put("state_topic", topic)
        put("value_template", "{{ value_json.state }}")
        if (position) {
            put("position_topic", topic)
            put("position_template", "{{ value_json.position }}")
            put("set_position_topic", "$topic/position/set")
        }
        put("command_topic", "$topic/set")
    }
    doc(topic, if (position) obj("state" to "open", "position" to 60) else obj("state" to "closed"))
    echo("$topic/set", topic) { p ->
        when (p) {
            "OPEN" -> if (position) obj("state" to "open", "position" to 100) else obj("state" to "open")
            "CLOSE" -> if (position) obj("state" to "closed", "position" to 0) else obj("state" to "closed")
            "STOP" -> obj("state" to "stopped")
            else -> null
        }
    }
    if (position) {
        echo("$topic/position/set", topic) { p ->
            p.toIntOrNull()?.coerceIn(0, 100)?.let { obj("state" to if (it == 0) "closed" else "open", "position" to it) }
        }
    }
}

internal fun DemoHouse.climate(id: String, device: String, area: String, topic: String) {
    val modes = listOf("off", "cool", "heat", "auto")
    val fanModes = listOf("auto", "silence", "1", "2", "3", "4", "5")
    config("climate", id, device, null, area) {
        putJsonArray("modes") { modes.forEach { add(it) } }
        put("min_temp", 16)
        put("max_temp", 30)
        put("temp_step", 0.5)
        put("current_temperature_topic", topic)
        put("current_temperature_template", "{{ value_json.current }}")
        put("temperature_state_topic", topic)
        put("temperature_state_template", "{{ value_json.target }}")
        put("mode_state_topic", topic)
        put("mode_state_template", "{{ value_json.mode }}")
        put("temperature_command_topic", "$topic/temperature/set")
        put("mode_command_topic", "$topic/mode/set")
        putJsonArray("fan_modes") { fanModes.forEach { add(it) } }
        put("fan_mode_state_topic", topic)
        put("fan_mode_state_template", "{{ value_json.fan_mode }}")
        put("fan_mode_command_topic", "$topic/fan_mode/set")
    }
    doc(topic, obj("current" to 22.4, "target" to 21.0, "mode" to "heat", "fan_mode" to "auto"))
    echo("$topic/temperature/set", topic) { p -> p.toDoubleOrNull()?.let { obj("target" to it) } }
    echo("$topic/mode/set", topic) { p -> if (p in modes) obj("mode" to p) else null }
    echo("$topic/fan_mode/set", topic) { p -> if (p in fanModes) obj("fan_mode" to p) else null }
}

internal fun DemoHouse.vacuum(id: String, device: String, area: String, topic: String) {
    val speeds = listOf("Silent", "Standard", "Medium", "Turbo", "Gentle", "Auto")
    val states = mapOf("start" to "cleaning", "pause" to "paused", "stop" to "idle", "return_to_base" to "returning")
    config("vacuum", id, device, null, area) {
        put("state_topic", topic)
        put("command_topic", "$topic/command")
        put("set_fan_speed_topic", "$topic/fan_speed/set")
        putJsonArray("fan_speed_list") { speeds.forEach { add(it) } }
        putJsonArray("supported_features") {
            listOf("start", "pause", "stop", "return_home", "locate", "fan_speed", "battery", "status").forEach { add(it) }
        }
    }
    doc(topic, obj("state" to "docked", "battery_level" to 100, "fan_speed" to "Standard"))
    echo("$topic/command", topic) { p -> states[p]?.let { obj("state" to it) } }
    echo("$topic/fan_speed/set", topic) { p -> if (p in speeds) obj("fan_speed" to p) else null }
}

/** The hub's media player contract: the whole state as JSON, `{"command": …}` JSON commands. Made-up songs, no cover. */
internal fun DemoHouse.mediaPlayer(id: String, device: String, area: String, topic: String) {
    val songs = listOf(
        Triple("Morning Tide", "The Paper Boats", "Harbour Lights"),
        Triple("Glass Garden", "Mira Vale", "Small Hours"),
        Triple("Northbound", "The Paper Boats", "Harbour Lights"),
    )
    var current = 0
    fun song(index: Int, state: String): JsonObject {
        val (title, artist, album) = songs[index]
        return obj(
            "state" to state, "title" to title, "artist" to artist, "album" to album,
            "color" to "#3d2466", "duration_s" to 214, "position_s" to 63,
        )
    }
    config("media_player", id, device, null, area) {
        put("state_topic", topic)
        put("command_topic", "$topic/set")
        putJsonArray("supported_features") { listOf("play", "pause", "next", "previous", "play_media").forEach { add(it) } }
    }
    doc(topic, song(current, "playing"))
    echo("$topic/set", topic) { p ->
        val command = runCatching { Json.parseToJsonElement(p).jsonObject["command"]?.jsonPrimitive?.content }.getOrNull()
        when (command) {
            "play" -> obj("state" to "playing")
            "pause" -> obj("state" to "paused")
            "next", "previous", "play_media" -> {
                current = (current + if (command == "previous") songs.size - 1 else 1) % songs.size
                song(current, "playing")
            }
            else -> null
        }
    }
}

internal fun DemoHouse.sensor(
    id: String, device: String, name: String?, area: String, topic: String,
    field: String, deviceClass: String, unit: String, stateClass: String = "measurement",
) = config("sensor", id, device, name, area) {
    put("state_topic", topic)
    put("value_template", "{{ value_json.$field }}")
    put("device_class", deviceClass)
    put("unit_of_measurement", unit)
    put("state_class", stateClass)
}

/** zigbee2mqtt style: JSON booleans for payload_on/off (a door contact is `true` when closed). */
internal fun DemoHouse.binarySensor(
    id: String, device: String, area: String, topic: String,
    deviceClass: String, field: String, onValue: Boolean, initial: Boolean,
) {
    config("binary_sensor", id, device, null, area) {
        put("state_topic", topic)
        put("value_template", "{{ value_json.$field }}")
        put("device_class", deviceClass)
        put("payload_on", onValue)
        put("payload_off", !onValue)
    }
    doc(topic, obj(field to initial))
}

/**
 * The WaterHeaterController as Nidoo discovers it (water heater view spec, Appendix A): one firmware JSON
 * topic, a `water_heater` with no modes whose tank temperature, heat/off mode and power/inlet attributes are
 * all templated from it, and three triac power numbers.
 */
internal fun DemoHouse.waterHeater(id: String, device: String, area: String, topic: String) {
    val tank = "{{ (80 + (0.35 - value_json.adc_result_mv / 1000) * 86.67) | round(1) }}"
    val triacs = "value_json.triac_0_power + value_json.triac_1_power + value_json.triac_2_power"
    config("water_heater", id, device, null, area) {
        putJsonArray("modes") { }
        put("unit_of_measurement", "°C")
        put("current_temperature_topic", topic)
        put("current_temperature_template", tank)
        put("mode_state_topic", topic)
        put("mode_state_template", "{{ \"heat\" if ($triacs) > 0 else \"off\" }}")
        put("json_attributes_topic", topic)
        put(
            "json_attributes_template",
            "{{ {\"inlet_temperature\": value_json.temp_0 | round(1), \"power\": (($triacs) / 3) | round | int} | tojson }}",
        )
    }
    config("sensor", "${id}_tank", device, "Tank temperature", area) {
        put("state_topic", topic)
        put("value_template", tank)
        put("device_class", "temperature")
        put("unit_of_measurement", "°C")
    }
    config("sensor", "${id}_inlet", device, "Cold water inlet temperature", area) {
        put("state_topic", topic)
        put("value_template", "{{ value_json.temp_0 | round(1) }}")
        put("device_class", "temperature")
        put("unit_of_measurement", "°C")
    }
    for (i in 0..2) {
        config("number", "${id}_triac_$i", device, "Power ${i + 1}", area) {
            put("state_topic", topic)
            put("value_template", "{{ value_json.triac_${i}_power }}")
            put("command_topic", "$topic/control")
            put("command_template", "{\"power$i\": {{ value | int }}}")
            put("min", 0)
            put("max", 100)
            put("step", 1)
            put("unit_of_measurement", "%")
        }
    }
    // Spec Appendix B: a 58 °C tank heating at 43 % on average, 17.9 °C at the inlet.
    doc(topic, obj("adc_result_mv" to 604, "triac_0_power" to 40, "triac_1_power" to 45, "triac_2_power" to 44, "temp_0" to 17.94))
    echo("$topic/control", topic) { p ->
        val command = runCatching { Json.parseToJsonElement(p).jsonObject }.getOrNull() ?: return@echo null
        val i = (0..2).firstOrNull { "power$it" in command } ?: return@echo null
        val power = (command["power$i"] as? JsonPrimitive)?.doubleOrNull?.roundToInt()?.coerceIn(0, 100) ?: return@echo null
        obj("triac_${i}_power" to power)
    }
}

internal fun DemoHouse.vacuum(area: String, topic: String) {
    val options = listOf("quiet", "balanced", "turbo")
    config("select", "demo_vacuum_mode", "Vacuum", "Power", area) {
        put("state_topic", topic)
        put("value_template", "{{ value_json.mode }}")
        put("command_topic", "$topic/mode/set")
        putJsonArray("options") { options.forEach { add(it) } }
    }
    config("button", "demo_vacuum_start", "Vacuum", "Start", area) {
        put("command_topic", "$topic/start")
    }
    doc(topic, obj("mode" to "balanced"))
    echo("$topic/mode/set", topic) { p -> if (p in options) obj("mode" to p) else null }
}

internal fun onOff(on: Boolean) = if (on) "ON" else "OFF"

internal fun obj(vararg pairs: Pair<String, Any>): JsonObject = buildJsonObject {
    for ((k, v) in pairs) when (v) {
        is String -> put(k, v)
        is Boolean -> put(k, v)
        is Number -> put(k, v)
        else -> error("unsupported demo value $v")
    }
}
