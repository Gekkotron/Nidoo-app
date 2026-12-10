package com.gekkotron.nidoo.alerts.text

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.Severity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.time.Instant
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class AlertTextTest {
    private val res: Resources get() = ApplicationProvider.getApplicationContext<android.content.Context>().resources

    private fun alert(loc: AlertLoc?, body: String = "Server body") = Alert(
        "a1", AlertChannel.CAMERA, Severity.INFO, "Driveway", body, null, null, null, emptyList(), "frigate",
        false, false, Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(0), loc,
    )

    private fun frigate(vararg args: Pair<String, String>) = alert(AlertLoc("frigate.object", mapOf(*args)))

    @Test
    fun `english sentences for every shape`() {
        assertEquals("Car detected", AlertText.body(frigate("label" to "car"), res))
        assertEquals("Car in Driveway", AlertText.body(frigate("label" to "car", "zone" to "Driveway"), res))
        assertEquals("Julien (person)", AlertText.body(frigate("label" to "person", "who" to "Julien"), res))
        assertEquals("Julien (person) in Driveway", AlertText.body(frigate("label" to "person", "who" to "Julien", "zone" to "Driveway"), res))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french sentences agree with the noun`() {
        assertEquals("Voiture détectée", AlertText.body(frigate("label" to "car"), res))
        assertEquals("Camion détecté", AlertText.body(frigate("label" to "truck"), res))
        assertEquals("Voiture dans la zone Driveway", AlertText.body(frigate("label" to "car", "zone" to "Driveway"), res))
        assertEquals("Julien (personne)", AlertText.body(frigate("label" to "person", "who" to "Julien"), res))
        assertEquals("Julien (personne) dans la zone Driveway", AlertText.body(frigate("label" to "person", "who" to "Julien", "zone" to "Driveway"), res))
    }

    @Test
    fun `unknown or differently-cased labels fall back to the body`() {
        assertEquals("Server body", AlertText.body(frigate("label" to "fire_hydrant"), res))
        assertEquals("Server body", AlertText.body(frigate("label" to "Car"), res))
        assertEquals("Server body", AlertText.body(frigate("zone" to "Driveway"), res))
    }

    @Test
    fun `no loc or an unknown key falls back to the body`() {
        assertEquals("Server body", AlertText.body(alert(null), res))
        assertEquals("Server body", AlertText.body(alert(AlertLoc("jeedom.door", mapOf("label" to "car"))), res))
    }

    @Test
    fun labelsCoverEveryFrigateLabel() {
        assertEquals(FrigateLabel.entries.toSet(), AlertText.FRIGATE_LABELS.keys)
        for (label in FrigateLabel.entries) {
            assert(AlertText.body(frigate("label" to label.raw), res) != "Server body") { label.raw }
        }
    }

    @Test
    @Config(qualifiers = "fr")
    fun `every label reads in french`() {
        for (label in AlertText.FRIGATE_LABELS.keys) {
            val text = AlertText.body(frigate("label" to label.raw), res)
            assert(text.contains("détecté")) { "${label.raw} → $text" }
        }
    }

    private fun system(key: String, vararg args: Pair<String, String>) = alert(AlertLoc(key, mapOf(*args)))

    private fun unreachable(service: String) =
        system("service.unreachable", "service" to service, "reason" to "connection refused", "minutes" to "5")

    private fun back(service: String) = system("service.reachable_again", "service" to service, "minutes" to "80")

    @Test
    fun `english hub restart`() {
        assertEquals("The hub restarted after an unexpected stop (down 3 min).", AlertText.body(system("hub.restarted_unexpectedly", "minutes" to "3"), res))
        assertEquals("The hub restarted after an unexpected stop (down 2 h 5 min).", AlertText.body(system("hub.restarted_unexpectedly", "minutes" to "125"), res))
        assertEquals("The hub restarted after an unexpected stop.", AlertText.body(system("hub.restarted_unexpectedly"), res))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french hub restart`() {
        assertEquals("Le hub a redémarré après un arrêt inattendu (hors service pendant 3 min).", AlertText.body(system("hub.restarted_unexpectedly", "minutes" to "3"), res))
        assertEquals("Le hub a redémarré après un arrêt inattendu.", AlertText.body(system("hub.restarted_unexpectedly"), res))
    }

    @Test
    fun `english service outages for every hub service`() {
        assertEquals("MQTT broker: no answer for 5 min (connection refused)", AlertText.body(unreachable("broker"), res))
        assertEquals("Zigbee2MQTT: no answer for 5 min (connection refused)", AlertText.body(unreachable("zigbee2mqtt"), res))
        assertEquals("Database: no answer for 5 min (connection refused)", AlertText.body(unreachable("database"), res))
        assertEquals("MQTT broker: answering again after 1 h 20 min", AlertText.body(back("broker"), res))
        assertEquals("Zigbee2MQTT: answering again after 1 h 20 min", AlertText.body(back("zigbee2mqtt"), res))
        assertEquals("Database: answering again after 1 h 20 min", AlertText.body(back("database"), res))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french service outages for every hub service`() {
        assertEquals("Broker MQTT : aucune réponse depuis 5 min (connection refused)", AlertText.body(unreachable("broker"), res))
        assertEquals("Zigbee2MQTT : aucune réponse depuis 5 min (connection refused)", AlertText.body(unreachable("zigbee2mqtt"), res))
        assertEquals("Base de données : aucune réponse depuis 5 min (connection refused)", AlertText.body(unreachable("database"), res))
        assertEquals("Broker MQTT : répond de nouveau après 1 h 20 min", AlertText.body(back("broker"), res))
        assertEquals("Zigbee2MQTT : répond de nouveau après 1 h 20 min", AlertText.body(back("zigbee2mqtt"), res))
        assertEquals("Base de données : répond de nouveau après 1 h 20 min", AlertText.body(back("database"), res))
    }

    @Test
    fun `the outside services read by their provider`() {
        assertEquals("Open-Meteo: no answer for 5 min (connection refused)", AlertText.body(unreachable("weather"), res))
        assertEquals("Solcast: answering again after 1 h 20 min", AlertText.body(back("solar"), res))
    }

    @Test
    fun `without minutes or reason the sentence stays whole`() {
        assertEquals("Database: no answer", AlertText.body(system("service.unreachable", "service" to "database"), res))
        assertEquals("Database: answering again", AlertText.body(system("service.reachable_again", "service" to "database"), res))
    }

    @Test
    fun `an unknown service reads as a generic service`() {
        assertEquals("Service mosquitto: no answer for 5 min (connection refused)", AlertText.body(unreachable("mosquitto"), res))
        assertEquals("Service mosquitto: answering again after 1 h 20 min", AlertText.body(back("mosquitto"), res))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `an unknown service reads as a generic service in french`() {
        assertEquals("Service mosquitto : aucune réponse depuis 5 min (connection refused)", AlertText.body(unreachable("mosquitto"), res))
        assertEquals("Service mosquitto : répond de nouveau après 1 h 20 min", AlertText.body(back("mosquitto"), res))
    }

    @Test
    fun `a service alert without its service falls back to the body`() {
        assertEquals("Server body", AlertText.body(system("service.unreachable", "minutes" to "5"), res))
        assertEquals("Server body", AlertText.body(system("hub.restarted_task_failed", "task" to "flow engine"), res))
    }

    @Test
    fun servicesCoverEveryHubService() {
        assertEquals(HubService.entries.toSet(), AlertText.SERVICE_NAMES.keys)
    }
}
