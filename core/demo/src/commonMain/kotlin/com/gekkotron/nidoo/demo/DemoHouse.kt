package com.gekkotron.nidoo.demo

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * A fake house published the way zigbee2mqtt and nidoo-bridge would: retained HA discovery configs,
 * one JSON state document per device, and a command topic that is echoed back into that document.
 * Thread-safe.
 */
class DemoHouse(
    private val random: Random = Random(7),
    /** Wall-clock Unix seconds, for a boost's end. */
    private val clock: () -> Long = { Clock.System.now().epochSeconds },
) {
    private class Echo(val stateTopic: String, val patch: (String) -> JsonObject?)

    private val lock = SynchronizedObject()
    private val configs = mutableListOf<DemoMessage>()
    internal val extras = mutableListOf<DemoMessage>()
    private val docs = linkedMapOf<String, JsonObject>()
    private val echoes = mutableMapOf<String, Echo>()

    /** The Climat zone documents (retained `nidoo/climate/zone/living/…`); the override is a JSON array. */
    private val climateDocs = linkedMapOf<String, String>()

    init {
        areas()
        light("demo_living_lamp", "Floor lamp", "Living room", "demo/living/lamp", on = true, brightness = 180)
        light("demo_kitchen_spots", "Kitchen spots", "Kitchen", "demo/kitchen/spots", on = false, brightness = 255)
        ledStrip("demo_bedroom_strip", "LED strip", "Bedroom", "demo/bedroom/strip")
        switch("demo_coffee", "Coffee machine", "Kitchen", "demo/kitchen/coffee", on = false, available = true)
        switch("demo_garage_plug", "Garage plug", "Garage", "demo/garage/plug", on = false, available = false)
        switch("demo_siren", "Siren", "Hallway", "demo/hallway/siren", on = false, available = true)
        cover("demo_living_shutter", "Shutter", "Living room", "demo/living/shutter")
        cover("demo_living_shutter_side", "Side shutter", "Living room", "demo/living/shutter_side")
        cover("demo_living_door_shutter", "Patio shutter", "Living room", "demo/living/door_shutter", position = false)
        rgbLight("demo_living_ceiling", "Ceiling", "Living room", "demo/living/ceiling")
        plainLight("demo_living_spot", "Spot", "Living room", "demo/living/spot")
        climate("demo_living_ac", "Air conditioner", "Living room", "demo/living/ac")
        vacuum("demo_living_vacuum", "Robot vacuum", "Living room", "demo/living/vacuum")
        mediaPlayer("demo_living_music", "Music", "Living room", "demo/living/music")
        sensor("demo_bedroom_temperature", "Bedroom", "Temperature", "Bedroom", "demo/bedroom/climate", "temperature", "temperature", "°C")
        sensor("demo_bedroom_humidity", "Bedroom", "Humidity", "Bedroom", "demo/bedroom/climate", "humidity", "humidity", "%")
        doc("demo/bedroom/climate", obj("temperature" to 19.6, "humidity" to 54))
        sensor("demo_outdoor_temperature", "Outdoor temperature", null, "Outside", OUTDOOR, "temperature", "temperature", "°C")
        doc(OUTDOOR, obj("temperature" to 14.2))
        sensor("demo_solar_power", "Solar production", null, "Garage", ENERGY, "solar", "power", "W")
        sensor("demo_grid_power", "Grid", null, "Garage", ENERGY, "grid", "power", "W")
        sensor("demo_house_power", "House consumption", null, "Garage", ENERGY, "house", "power", "W")
        sensor("demo_water_heater_power", "Water heater", null, "Garage", ENERGY, "water_heater", "power", "W")
        sensor("demo_ac_power", "Air conditioner power", null, "Living room", ENERGY, "ac", "power", "W")
        // Lifetime counters share their power sensor's device so automatic pairing finds them.
        sensor("demo_solar_energy", "Solar production", "Energy", "Garage", ENERGY, "solar_kwh", "energy", "kWh", "total_increasing")
        sensor("demo_grid_energy", "Grid", "Energy", "Garage", ENERGY, "grid_kwh", "energy", "kWh", "total_increasing")
        sensor("demo_house_energy", "House consumption", "Energy", "Garage", ENERGY, "house_kwh", "energy", "kWh", "total_increasing")
        sensor("demo_water_heater_energy", "Water heater", "Energy", "Garage", ENERGY, "water_heater_kwh", "energy", "kWh", "total_increasing")
        sensor("demo_ac_energy", "Air conditioner power", "Energy", "Living room", ENERGY, "ac_kwh", "energy", "kWh", "total_increasing")
        doc(
            ENERGY,
            obj(
                "solar" to 2140, "grid" to -380, "house" to 1760, "water_heater" to 900, "ac" to 350,
                "solar_kwh" to 5821.4, "grid_kwh" to 3290.7, "house_kwh" to 7413.2, "water_heater_kwh" to 1186.9, "ac_kwh" to 642.3,
            ),
        )
        binarySensor("demo_front_door", "Front door", "Hallway", "demo/hallway/door", "door", "contact", onValue = false, initial = true)
        binarySensor("demo_hallway_motion", "Hallway motion", "Hallway", "demo/hallway/motion", "motion", "occupancy", onValue = true, initial = false)
        binarySensor("demo_bedroom_window", "Bedroom window", "Bedroom", "demo/bedroom/window", "window", "contact", onValue = false, initial = false)
        binarySensor("demo_kitchen_smoke", "Kitchen smoke", "Kitchen", "demo/kitchen/smoke", "smoke", "smoke", onValue = true, initial = false)
        binarySensor("demo_garage_leak", "Garage leak", "Garage", "demo/garage/leak", "moisture", "water_leak", onValue = true, initial = false)
        alarm("demo_alarm", "Alarm", "Hallway", ALARM)
        waterHeater("demo_water_heater", "Water heater", "Garage", "demo/water_heater")
        vacuum("Living room", "demo/living/vacuum")
        dashboards()
        flows()
        climatZone()
        override("demo_outdoor_temperature", """{"cardStyle":"hero_weather"}""")
        override("demo_living_lamp", """{"favorite":true}""")
        override("demo_living_ac", """{"favorite":true}""")
        override("demo_solar_power", """{"energyRole":"solar"}""")
        override("demo_grid_power", """{"energyRole":"grid"}""")
        override("demo_house_power", """{"energyRole":"house"}""")
        override("demo_water_heater_power", """{"energyRole":"consumer","energyIcon":"water_heater"}""")
        override("demo_ac_power", """{"energyRole":"consumer"}""")
        override("demo_siren", """{"securityAction":true}""")
        override("demo_alarm_intrusion", """{"securityAction":true,"securityAsk":false}""")
    }

    /** Configs first, then overrides and areas, then state: the order a real broker replays retained messages. */
    fun retainedMessages(): List<DemoMessage> = synchronized(lock) {
        configs + extras + docs.map { (topic, json) -> DemoMessage(topic, json.toString()) } +
            climateDocs.map { (topic, payload) -> DemoMessage(topic, payload) }
    }

    /**
     * What the hub does with a Climat hold command on [topic]: the zone's new `override` and
     * `decision`. Null when [topic] is not the demo zone's hold command; empty when the payload
     * is refused (no duration, bad JSON), as the hub only logs it.
     */
    fun onClimateCommand(topic: String, payload: String): List<DemoMessage>? = synchronized(lock) {
        if (topic != "$CLIMAT_ZONE/hold/set") return null
        if (payload.isEmpty()) return climatSchedule()
        val request = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return emptyList()
        val setpoint = (request["setpoint"] as? JsonPrimitive)?.doubleOrNull ?: return emptyList()
        val minutes = (request["minutes"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return emptyList()
        val until = clock() + minutes * 60L
        val ends = localHourMinute(until)
        climateDocs["$CLIMAT_ZONE/override"] =
            """[{"entity":null,"setpoint":$setpoint,"mode":null,"until":$until,"origin":"user"}]"""
        climateDocs["$CLIMAT_ZONE/decision"] = climatDecision("boost", setpoint, "Boost to $setpoint °C until $ends")
        return climatMessages()
    }

    /** The state message a real device would publish after receiving [payload] on [topic], or null. */
    fun onCommand(topic: String, payload: String): DemoMessage? = synchronized(lock) {
        val echo = echoes[topic] ?: return null
        val patch = echo.patch(payload) ?: return null
        val merged = JsonObject(docs.getValue(echo.stateTopic) + patch)
        docs[echo.stateTopic] = merged
        return DemoMessage(echo.stateTopic, merged.toString())
    }

    /** The house's current state document for [topic], or null when it has none. Delayed echoes publish this, never a snapshot. */
    fun current(topic: String): DemoMessage? = synchronized(lock) {
        docs[topic]?.let { DemoMessage(topic, it.toString()) } ?: climateDocs[topic]?.let { DemoMessage(topic, it) }
    }

    /** One step of live sensor noise: solar and house drift, grid follows, outdoor temperature wobbles. */
    fun tick(): List<DemoMessage> = synchronized(lock) {
        val energy = docs.getValue(ENERGY)
        val solar = (energy.number("solar") + random.nextInt(-150, 151)).coerceIn(0.0, 4200.0)
        val house = (energy.number("house") + random.nextInt(-120, 121)).coerceIn(300.0, 3500.0)
        val heater = (energy.number("water_heater") + random.nextInt(-60, 61)).coerceIn(0.0, 1500.0)
        val ac = (energy.number("ac") + random.nextInt(-40, 41)).coerceIn(0.0, 800.0)
        docs[ENERGY] = obj(
            "solar" to solar.roundToInt(), "grid" to (house - solar).roundToInt(), "house" to house.roundToInt(),
            "water_heater" to heater.roundToInt(), "ac" to ac.roundToInt(),
            "solar_kwh" to counter(energy, "solar_kwh", solar),
            "grid_kwh" to counter(energy, "grid_kwh", (house - solar).coerceAtLeast(0.0)),
            "house_kwh" to counter(energy, "house_kwh", house),
            "water_heater_kwh" to counter(energy, "water_heater_kwh", heater),
            "ac_kwh" to counter(energy, "ac_kwh", ac),
        )
        val outdoor = docs.getValue(OUTDOOR).number("temperature") + random.nextInt(-1, 2) / 10.0
        docs[OUTDOOR] = obj("temperature" to (outdoor * 10).roundToInt() / 10.0)
        val alarm = docs.getValue(ALARM)
        val next = when (alarm.text("state")) {
            "arming" -> alarm.text("target")
            "pending" -> "triggered"
            else -> null
        }
        val alarmMessages = if (next != null) {
            docs[ALARM] = JsonObject(alarm + ("state" to JsonPrimitive(next)))
            listOf(DemoMessage(ALARM, docs.getValue(ALARM).toString()))
        } else {
            emptyList()
        }
        return listOf(DemoMessage(ENERGY, docs.getValue(ENERGY).toString()), DemoMessage(OUTDOOR, docs.getValue(OUTDOOR).toString())) + alarmMessages
    }

    /** A lifetime counter advanced by one tick of [watts], rounded to 0.01 kWh; demo ticks are sped up so it visibly moves. */
    private fun counter(doc: JsonObject, key: String, watts: Double): Double =
        ((doc.number(key) + watts / 1_000 * COUNTER_STEP_HOURS) * 100).roundToInt() / 100.0

    /** One active Climat zone, the living room's AC, on its schedule (no room thermometer in the demo). */
    private fun climatZone() {
        climateDocs["$CLIMAT_ZONE/settings"] = """{"state":"active","entities":["demo_living_ac"],"sensor":null}"""
        climatSchedule()
    }

    private fun climatSchedule(): List<DemoMessage> {
        climateDocs["$CLIMAT_ZONE/override"] = "[]"
        climateDocs["$CLIMAT_ZONE/decision"] = climatDecision("schedule", 20.0, "Schedule: 20.0 °C")
        return climatMessages()
    }

    private fun climatDecision(source: String, setpoint: Double, reason: String): String =
        """{"zone":"living","mode":"heat","setpoint":$setpoint,"source":"$source","reason":"$reason","reading":19.4,""" +
            """"home":true,"applied":true,"at":${clock()},"entities":{"demo_living_ac":{"setpoint":$setpoint,"mode":"heat","held":false}}}"""

    private fun climatMessages(): List<DemoMessage> =
        listOf("override", "decision").map { DemoMessage("$CLIMAT_ZONE/$it", climateDocs.getValue("$CLIMAT_ZONE/$it")) }

    private fun areas() {
        val areas = listOf("Living room", "Kitchen", "Bedroom", "Hallway", "Garage").withIndex().joinToString(",") { (i, name) ->
            """{"id":"${name.lowercase().replace(' ', '_')}","name":"$name","order":${i + 1}}"""
        }
        extras += DemoMessage("nidoo/ui/_areas", """{"areas":[$areas]}""")
    }

    /**
     * A few retained flows and the label catalog, the way the hub publishes them: a Season choice (Winter, picked, and
     * Summer) and a standalone Holidays label. Only the fields the app reads; the demo has no flow engine, and its
     * flow writes are applied by the app's demo client.
     */
    private fun flows() {
        fun flow(id: String, name: String, area: String, enabled: Boolean, vararg labels: String) {
            val labelList = labels.joinToString(",") { "\"$it\"" }
            extras += DemoMessage(
                "nidoo/automation/$id",
                """{"id":"$id","name":"$name","area":"$area","enabled":$enabled,"labels":[$labelList],"nodes":[],"edges":[]}""",
            )
        }
        flow("demo_morning_heating", "Morning heating", "living_room", true, "winter")
        flow("demo_night_setback", "Night setback", "bedroom", true, "winter")
        flow("demo_afternoon_cooling", "Afternoon cooling", "living_room", false, "summer")
        flow("demo_shade_shutters", "Close shutters in the heat", "living_room", false, "summer")
        flow("demo_presence_lights", "Presence lights", "hallway", false, "holidays")
        flow("demo_morning_coffee", "Morning coffee", "kitchen", true)
        extras += DemoMessage(
            "nidoo/flow_labels",
            """{"labels":[{"id":"winter","name":"Winter","color":"blue","choice":"season"},""" +
                """{"id":"summer","name":"Summer","color":"amber","choice":"season"},""" +
                """{"id":"holidays","name":"Holidays","color":"green"}],""" +
                """"choices":[{"id":"season","name":"Season","current":"winter"}]}""",
        )
    }

    /** Two retained dashboards the way the hub publishes them; no flow buttons. */
    private fun dashboards() {
        fun w(id: String, kind: String, span: String, config: String, row: Int? = null, col: Int? = null) =
            """{"id":"$id","kind":"$kind","span":"$span","config":$config""" +
                (if (row != null) ""","pos":{"row":$row,"col":$col}""" else "") + "}"
        val evening = listOf(
            w("w1", "light", "1x1", """{"entity_id":"demo_living_lamp"}""", 0, 0),
            w("w2", "cover", "1x1", """{"entity_id":"demo_living_shutter"}""", 0, 1),
            w("w3", "room_group", "2x1", """{"area_id":"living_room"}""", 1, 0),
            w("w4", "climate", "1x1", """{"entity_id":"demo_living_ac"}""", 2, 0),
            w("w5", "lock", "1x1", """{"entity_id":"demo_front_door"}""", 2, 1),
        )
        val energy = listOf(
            w("e1", "energy_stat", "1x1", """{"metric":"pv_power_now"}"""),
            w("e2", "energy_stat", "1x1", """{"metric":"self_consumption_pct"}"""),
            w("e3", "energy_stat", "2x1", """{"metric":"today_kwh"}"""),
            w("e4", "history_chart", "2x2", """{"entity_id":"demo_bedroom_temperature","range":"24h"}"""),
        )
        extras += DemoMessage("nidoo/ui/dashboards/evening", """{"id":"evening","name":"Soirée","order":1,"show_header":true,"widgets":[${evening.joinToString(",")}]}""")
        extras += DemoMessage("nidoo/ui/dashboards/energy", """{"id":"energy","name":"Énergie","order":2,"widgets":[${energy.joinToString(",")}]}""")
    }

    private fun override(id: String, json: String) {
        extras += DemoMessage("nidoo/ui/$id", json)
    }

    internal fun config(component: String, id: String, device: String, name: String?, area: String, body: JsonObjectBuilder.() -> Unit) {
        val json = buildJsonObject {
            put("unique_id", id)
            if (name == null) put("name", JsonPrimitive(null as String?)) else put("name", name)
            put("device", buildJsonObject {
                putJsonArray("identifiers") { add("demo_" + device.lowercase().replace(' ', '_')) }
                put("name", device)
                put("manufacturer", "Nidoo demo")
                put("suggested_area", area)
            })
            body()
        }
        configs += DemoMessage("homeassistant/$component/nidoo_demo/$id/config", json.toString())
    }

    internal fun doc(topic: String, json: JsonObject) {
        docs[topic] = json
    }

    internal fun echo(commandTopic: String, stateTopic: String, patch: (String) -> JsonObject?) {
        echoes[commandTopic] = Echo(stateTopic, patch)
    }

    /** A remote-code panel like the spec's bridge (security spec Appendix A); delays advance on [tick]. */
    private fun alarm(id: String, device: String, area: String, topic: String) {
        config("alarm_control_panel", id, device, null, area) {
            put("state_topic", topic)
            put("value_template", "{{ value_json.state }}")
            put("command_topic", "$topic/set")
            put("code", "REMOTE_CODE")
            put("code_arm_required", false)
            put("code_disarm_required", true)
            put("command_template", """{"action":"{{ action }}","code":"{{ code }}"}""")
            putJsonArray("supported_features") { listOf("arm_home", "arm_away", "arm_night").forEach { add(it) } }
        }
        doc(topic, obj("state" to "disarmed"))
        echo("$topic/set", topic) { p -> alarmCommand(topic, p) }
        config("button", "demo_alarm_intrusion", device, "Simulate intrusion", area) { put("command_topic", "$topic/intrude") }
        echo("$topic/intrude", topic) { if (docs.getValue(topic).text("state").startsWith("armed_")) obj("state" to "pending") else null }
    }

    /** Arming goes through `arming`; disarming needs [DEMO_CODE], and a wrong code republishes the current state. */
    private fun alarmCommand(topic: String, payload: String): JsonObject? {
        val command = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val action = command.text("action")
        return when {
            action == "DISARM" -> if (command.text("code") == DEMO_CODE) obj("state" to "disarmed") else obj("state" to docs.getValue(topic).text("state"))
            action in ARMED -> obj("state" to "arming", "target" to ARMED.getValue(action))
            else -> null
        }
    }

    private companion object {
        const val CLIMAT_ZONE = "nidoo/climate/zone/living"
        const val ENERGY = "demo/energy"
        const val COUNTER_STEP_HOURS = 0.05
        const val OUTDOOR = "demo/outdoor"
        const val ALARM = "demo/alarm"
        const val DEMO_CODE = "1234"
        val ARMED = mapOf("ARM_HOME" to "armed_home", "ARM_AWAY" to "armed_away", "ARM_NIGHT" to "armed_night")

        fun JsonObject.number(key: String): Double = (get(key) as JsonPrimitive).doubleOrNull ?: 0.0
        fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
