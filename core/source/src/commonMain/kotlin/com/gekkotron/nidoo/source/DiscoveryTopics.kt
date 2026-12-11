package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.climate.ClimateTopics
import com.gekkotron.nidoo.model.NidooJson
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.AREAS_TOPIC
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.DASHBOARD_PREFIX
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.FLOW_PREFIX
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.HUB_GROUP_DEFINITION_SUFFIX
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.HUB_GROUP_PREFIX
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.UI_PREFIX
import com.gekkotron.nidoo.source.discovery.DiscoveryParser
import com.gekkotron.nidoo.source.discovery.DiscoveryResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject

// How MqttDiscoverySource sorts the topics it reads: flows, dashboards, Climat documents, hub groups, overrides.

/** The flow id of an `nidoo/automation/<id>` topic (exactly one non-empty segment after the prefix), else null. */
internal fun flowIdOf(topic: String): String? =
    topic.takeIf { it.startsWith(FLOW_PREFIX) }?.removePrefix(FLOW_PREFIX)?.takeIf { it.isNotEmpty() && '/' !in it }

/**
 * A Climat engine topic (`nidoo/climate/house`, `nidoo/climate/zone/…`: zone documents and the
 * hold command), never an entity. The hub's climate devices are discovered under the same
 * prefix (`nidoo/climate/<node>/climate/config`); those end in `/config` and stay discovery.
 */
internal fun isClimateDocument(topic: String): Boolean =
    !topic.endsWith("/config") &&
        (topic == ClimateTopics.PREFIX + "/house" || topic.startsWith(ClimateTopics.PREFIX + "/zone/"))

/** The dashboard id of an `nidoo/ui/dashboards/<id>` topic (exactly one non-empty segment), else null. */
internal fun dashboardIdOf(topic: String): String? =
    topic.takeIf { it.startsWith(DASHBOARD_PREFIX) }?.removePrefix(DASHBOARD_PREFIX)?.takeIf { it.isNotEmpty() && '/' !in it }

/** `nidoo/ui/` documents that are not entity overrides (`_home`, `_types`, `ambiances/x`, nested dashboards...), except [AREAS_TOPIC]. */
internal fun isIgnoredUiDocument(topic: String): Boolean {
    if (!topic.startsWith(UI_PREFIX) || topic == AREAS_TOPIC) return false
    val rest = topic.removePrefix(UI_PREFIX)
    return rest.startsWith("_") || '/' in rest
}

internal fun hubGroupIdOf(topic: String): String =
    topic.removePrefix(HUB_GROUP_PREFIX).removeSuffix(HUB_GROUP_DEFINITION_SUFFIX)

/** Restore order: configs first so state messages find their entity, then overrides, then hub groups, then states. */
internal fun restoreRank(topic: String, prefixes: Set<String>): Int = when {
    topic.endsWith("/config") && prefixes.any { topic.startsWith("$it/") } -> 0
    topic.startsWith(UI_PREFIX) -> 1
    topic.startsWith(HUB_GROUP_PREFIX) && topic.endsWith(HUB_GROUP_DEFINITION_SUFFIX) -> 2
    else -> 3
}

/** An alarm panel's `code` is its PIN: it never goes to the cache (entity cache spec §1.5). */
internal fun redact(topic: String, payload: String, prefixes: Set<String>): String? {
    if (prefixes.none { topic.startsWith("$it/alarm_control_panel/") }) return payload
    val config = try {
        NidooJson.parseToJsonElement(payload) as? JsonObject
    } catch (e: SerializationException) {
        null
    } ?: return null
    return if ("code" in config) JsonObject(config - "code").toString() else payload
}

/** The discovery config at [topic] under the first of [prefixes] it belongs to, else [DiscoveryResult.NotDiscovery]. */
internal fun parseDiscovery(topic: String, payload: String, prefixes: Set<String>): DiscoveryResult {
    for (p in prefixes) {
        val r = DiscoveryParser.parse(p, topic, payload)
        if (r !is DiscoveryResult.NotDiscovery) return r
    }
    return DiscoveryResult.NotDiscovery
}
