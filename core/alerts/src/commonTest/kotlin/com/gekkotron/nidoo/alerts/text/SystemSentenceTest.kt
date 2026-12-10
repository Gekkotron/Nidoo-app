package com.gekkotron.nidoo.alerts.text

import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.Severity
import com.gekkotron.nidoo.alerts.text.SystemSentence.HubRestarted
import com.gekkotron.nidoo.alerts.text.SystemSentence.ServiceBack
import com.gekkotron.nidoo.alerts.text.SystemSentence.ServiceUnreachable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class SystemSentenceTest {
    private fun alert(loc: AlertLoc?) = Alert(
        "a1", AlertChannel.SYSTEM, Severity.WARNING, "Hub restarted", "Server body", null, null, null, emptyList(), "system",
        false, false, Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(0), loc,
    )

    private fun sentence(key: String, vararg args: Pair<String, String>) = systemSentence(alert(AlertLoc(key, mapOf(*args))))

    @Test
    fun hubRestartedWithAndWithoutMinutes() {
        assertEquals(HubRestarted(3), sentence("hub.restarted_unexpectedly", "minutes" to "3"))
        assertEquals(HubRestarted(null), sentence("hub.restarted_unexpectedly"))
        assertEquals(HubRestarted(null), sentence("hub.restarted_unexpectedly", "minutes" to "soon"))
        assertEquals(HubRestarted(null), sentence("hub.restarted_unexpectedly", "minutes" to "-2"))
    }

    @Test
    fun serviceUnreachableForEveryHubService() {
        for (service in listOf("broker", "zigbee2mqtt", "database")) {
            assertEquals(
                ServiceUnreachable(service, 5, "connection refused"),
                sentence("service.unreachable", "service" to service, "reason" to "connection refused", "minutes" to "5"),
            )
        }
    }

    @Test
    fun serviceReachableAgainForEveryHubService() {
        for (service in listOf("broker", "zigbee2mqtt", "database")) {
            assertEquals(ServiceBack(service, 80), sentence("service.reachable_again", "service" to service, "minutes" to "80"))
        }
    }

    @Test
    fun aBlankReasonAndBadMinutesAreLeftOut() {
        assertEquals(
            ServiceUnreachable("database", null, null),
            sentence("service.unreachable", "service" to "database", "reason" to " ", "minutes" to "five"),
        )
        assertEquals(ServiceBack("broker", null), sentence("service.reachable_again", "service" to "broker"))
    }

    @Test
    fun anUnknownServiceIsKeptForTheGenericText() {
        val unreachable = sentence("service.unreachable", "service" to "mosquitto", "minutes" to "5") as ServiceUnreachable
        assertEquals("mosquitto", unreachable.service)
        assertNull(unreachable.known)
        assertEquals(HubService.DATABASE, ServiceBack("database", 1).known)
        assertEquals(HubService.ZIGBEE2MQTT, ServiceBack("zigbee2mqtt", 1).known)
    }

    @Test
    fun noServiceOrAnotherKeyHasNoSentence() {
        assertNull(sentence("service.unreachable", "minutes" to "5"))
        assertNull(sentence("service.reachable_again", "service" to "", "minutes" to "5"))
        assertNull(sentence("frigate.object", "label" to "car"))
        assertNull(sentence("hub.restarted_task_failed", "task" to "flow engine"))
        assertNull(systemSentence(alert(null)))
    }

    @Test
    fun durationsReadInHoursAndMinutes() {
        assertEquals("0 min", durationText(0))
        assertEquals("5 min", durationText(5))
        assertEquals("1 h", durationText(60))
        assertEquals("1 h 20 min", durationText(80))
        assertEquals("26 h 1 min", durationText(1561))
    }
}
