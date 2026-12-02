package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.Severity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.time.Instant

internal fun bodyAlert(loc: AlertLoc?, body: String = "Server body") = Alert(
    "a1", AlertChannel.CAMERA, Severity.INFO, "Driveway", body, null, null, null, emptyList(), "frigate",
    false, false, Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(0), loc,
)

internal fun frigateAlert(vararg args: Pair<String, String>) = bodyAlert(AlertLoc("frigate.object", mapOf(*args)))

/** Localized alerts spec §5.2, in common: the sentence a Frigate hint names, or the server body. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp")
class AlertBodyTest {
    @get:Rule
    val compose = createComposeRule()

    private fun assertBody(alert: Alert, expected: String) {
        compose.setContent { Text(alertBody(alert)) }
        compose.onNodeWithText(expected).assertExists()
    }

    @Test
    fun `a label alone is detected`() = assertBody(frigateAlert("label" to "car"), "Car detected")

    @Test
    fun `a label in a zone`() = assertBody(frigateAlert("label" to "car", "zone" to "Driveway"), "Car in Driveway")

    @Test
    fun `a recognized person`() = assertBody(frigateAlert("label" to "person", "who" to "Julien"), "Julien (person)")

    @Test
    fun `a recognized person in a zone`() =
        assertBody(frigateAlert("label" to "person", "who" to "Julien", "zone" to "Driveway"), "Julien (person) in Driveway")

    @Test
    fun `an unknown label falls back to the body`() = assertBody(frigateAlert("label" to "fire_hydrant"), "Server body")

    @Test
    fun `a differently-cased label falls back to the body`() = assertBody(frigateAlert("label" to "Car"), "Server body")

    @Test
    fun `no label falls back to the body`() = assertBody(frigateAlert("zone" to "Driveway"), "Server body")

    @Test
    fun `no loc falls back to the body`() = assertBody(bodyAlert(null), "Server body")

    @Test
    fun `an unknown key falls back to the body`() = assertBody(bodyAlert(AlertLoc("jeedom.door", mapOf("label" to "car"))), "Server body")
}
