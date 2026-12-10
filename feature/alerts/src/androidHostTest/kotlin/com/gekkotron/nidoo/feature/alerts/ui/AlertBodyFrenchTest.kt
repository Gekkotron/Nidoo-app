package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.alerts.Alert
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The French sentences agree with the noun (localized alerts spec §5.3). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "fr-w411dp-h914dp")
class AlertBodyFrenchTest {
    @get:Rule
    val compose = createComposeRule()

    private fun assertBody(alert: Alert, expected: String) {
        compose.setContent { Text(alertBody(alert)) }
        compose.onNodeWithText(expected).assertExists()
    }

    @Test
    fun `a feminine noun alone`() = assertBody(frigateAlert("label" to "car"), "Voiture détectée")

    @Test
    fun `a masculine noun alone`() = assertBody(frigateAlert("label" to "truck"), "Camion détecté")

    @Test
    fun `a label in a zone`() = assertBody(frigateAlert("label" to "car", "zone" to "Driveway"), "Voiture dans la zone Driveway")

    @Test
    fun `a recognized person`() = assertBody(frigateAlert("label" to "person", "who" to "Julien"), "Julien (personne)")

    @Test
    fun `a recognized person in a zone`() =
        assertBody(frigateAlert("label" to "person", "who" to "Julien", "zone" to "Driveway"), "Julien (personne) dans la zone Driveway")

    @Test
    fun `an unknown label falls back to the body`() = assertBody(frigateAlert("label" to "fire_hydrant"), "Server body")

    @Test
    fun `a hub restart with its downtime`() =
        assertBody(systemAlert("hub.restarted_unexpectedly", "minutes" to "3"), "Le hub a redémarré après un arrêt inattendu (hors service pendant 3 min).")

    @Test
    fun `a hub restart with an unknown downtime`() =
        assertBody(systemAlert("hub.restarted_unexpectedly"), "Le hub a redémarré après un arrêt inattendu.")

    @Test
    fun `the broker is unreachable`() = assertBody(unreachableAlert("broker"), "Broker MQTT : aucune réponse depuis 5 min (connection refused)")

    @Test
    fun `zigbee2mqtt is unreachable`() = assertBody(unreachableAlert("zigbee2mqtt"), "Zigbee2MQTT : aucune réponse depuis 5 min (connection refused)")

    @Test
    fun `the database is unreachable`() = assertBody(unreachableAlert("database"), "Base de données : aucune réponse depuis 5 min (connection refused)")

    @Test
    fun `the broker is back`() = assertBody(backAlert("broker"), "Broker MQTT : répond de nouveau après 1 h 20 min")

    @Test
    fun `zigbee2mqtt is back`() = assertBody(backAlert("zigbee2mqtt"), "Zigbee2MQTT : répond de nouveau après 1 h 20 min")

    @Test
    fun `the database is back`() = assertBody(backAlert("database"), "Base de données : répond de nouveau après 1 h 20 min")

    @Test
    fun `an unknown service reads as a generic service`() =
        assertBody(backAlert("mosquitto"), "Service mosquitto : répond de nouveau après 1 h 20 min")
}
