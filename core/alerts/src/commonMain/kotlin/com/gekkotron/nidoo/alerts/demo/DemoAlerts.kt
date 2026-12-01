package com.gekkotron.nidoo.alerts.demo

import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertAction
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.Severity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Six fixed alerts for the demo house, previews and screenshots (push alerts spec §7.6). Pictures are `demo://` resources. */
object DemoAlerts {
    const val FRONT_DOOR_IMAGE = "demo://front_door"
    const val GARDEN_IMAGE = "demo://garden"
    const val GARAGE_IMAGE = "demo://garage"

    fun all(now: Instant): List<Alert> = listOf(
        demo("demo-security", AlertChannel.SECURITY, Severity.WARNING, "Front door opened", "The entrance door opened while the alarm was armed.", 2.minutes, now, image = FRONT_DOOR_IMAGE),
        demo("demo-camera", AlertChannel.CAMERA, Severity.INFO, "Person in the garden", "A person was detected near the back fence.", 18.minutes, now, image = GARDEN_IMAGE, loc = AlertLoc("frigate.object", mapOf("label" to "person", "zone" to "Garden"))),
        demo("demo-alarm", AlertChannel.ALARM, Severity.CRITICAL, "Alarm triggered", "The garage door was forced. The alarm has been disarmed since.", 1.hours, now, image = GARAGE_IMAGE, resolved = true, actions = listOf(AlertAction("silence", "Silence the siren"), AlertAction("disarm", "Disarm"))),
        demo("demo-energy", AlertChannel.ENERGY, Severity.INFO, "Solar peak", "Production reached 3.2 kW, the best of the week.", 3.hours, now),
        demo("demo-climate", AlertChannel.CLIMATE, Severity.WARNING, "The living room is warm", "The temperature is 26.4 °C.", 26.hours, now),
        demo("demo-system", AlertChannel.SYSTEM, Severity.INFO, "Gateway reconnected", "The remote gateway is back after a short outage.", 50.hours, now),
    )

    private fun demo(
        id: String,
        channel: AlertChannel,
        severity: Severity,
        title: String,
        body: String,
        ago: Duration,
        now: Instant,
        image: String? = null,
        resolved: Boolean = false,
        actions: List<AlertAction> = emptyList(),
        loc: AlertLoc? = null,
    ): Alert {
        val sent = now - ago
        return Alert(id, channel, severity, title, body, image, null, null, actions, "demo", false, resolved, sent, sent, loc)
    }
}
