package com.gekkotron.nidoo.alerts.text

import com.gekkotron.nidoo.alerts.Alert

/**
 * The services the hub's outage alerts name by their `service` argument (hub docs: push-notifications.md, "Service
 * outage pushes"): its own three, plus the two outside services that send the same keys. [raw] is the id on the wire.
 */
enum class HubService(val raw: String) {
    BROKER("broker"),
    ZIGBEE2MQTT("zigbee2mqtt"),
    DATABASE("database"),
    WEATHER("weather"),
    SOLAR("solar"),
    ;

    companion object {
        fun fromRaw(raw: String): HubService? = entries.firstOrNull { it.raw == raw }
    }
}

/** A system-health hint from the hub, parsed. A [minutes] the hub left out, or could not be read, is null. */
sealed interface SystemSentence {
    /** `hub.restarted_unexpectedly`: the hub came back after a crash, a power cut or a kill. */
    data class HubRestarted(val minutes: Int?) : SystemSentence

    /** `service.unreachable`: no answer from [service] for [minutes], with the hub's own (English) [reason]. */
    data class ServiceUnreachable(val service: String, val minutes: Int?, val reason: String?) : SystemSentence {
        /** The service by name, or null for one this app does not know: it then reads as a generic service. */
        val known: HubService? get() = HubService.fromRaw(service)
    }

    /** `service.reachable_again`: [service] answers again after an outage of [minutes]. */
    data class ServiceBack(val service: String, val minutes: Int?) : SystemSentence {
        val known: HubService? get() = HubService.fromRaw(service)
    }
}

/**
 * The system-health sentence [alert] asks for, or null when it has none: no hint, another key, or an outage alert
 * without its `service`. A blank `reason` and a `minutes` that is not a whole number of zero or more count as missing.
 */
fun systemSentence(alert: Alert): SystemSentence? {
    val loc = alert.loc ?: return null
    val minutes = loc.args["minutes"]?.toIntOrNull()?.takeIf { it >= 0 }
    val service = loc.args["service"]?.takeIf { it.isNotBlank() }
    return when (loc.key) {
        "hub.restarted_unexpectedly" -> SystemSentence.HubRestarted(minutes)
        "service.unreachable" -> service?.let {
            SystemSentence.ServiceUnreachable(it, minutes, loc.args["reason"]?.takeIf { reason -> reason.isNotBlank() })
        }
        "service.reachable_again" -> service?.let { SystemSentence.ServiceBack(it, minutes) }
        else -> null
    }
}

/** A downtime as the hub writes it, the same in English and French: `5 min`, `1 h`, `1 h 20 min`. */
fun durationText(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "$rest min"
        rest == 0 -> "$hours h"
        else -> "$hours h $rest min"
    }
}
