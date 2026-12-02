package com.gekkotron.nidoo.alerts.text

import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.Severity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class FrigateSentenceTest {
    private fun alert(loc: AlertLoc?) = Alert(
        "a1", AlertChannel.CAMERA, Severity.INFO, "Driveway", "Server body", null, null, null, emptyList(), "frigate",
        false, false, Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(0), loc,
    )

    private fun frigate(vararg args: Pair<String, String>) = alert(AlertLoc("frigate.object", mapOf(*args)))

    @Test
    fun carWithZone() {
        assertEquals(FrigateSentence(FrigateLabel.CAR, null, "Driveway"), frigateSentence(frigate("label" to "car", "zone" to "Driveway")))
    }

    @Test
    fun personWithWho() {
        assertEquals(FrigateSentence(FrigateLabel.PERSON, "Julien", null), frigateSentence(frigate("label" to "person", "who" to "Julien")))
    }

    @Test
    fun blankWhoIsNull() {
        assertEquals(FrigateSentence(FrigateLabel.CAR, null, null), frigateSentence(frigate("label" to "car", "who" to " ", "zone" to "")))
    }

    @Test
    fun upperCaseLabelIsNotMatched() {
        assertNull(frigateSentence(frigate("label" to "Car")))
    }

    @Test
    fun unknownLabelIsNull() {
        assertNull(frigateSentence(frigate("label" to "fire_hydrant")))
    }

    @Test
    fun missingLabelIsNull() {
        assertNull(frigateSentence(frigate("zone" to "Driveway")))
    }

    @Test
    fun otherKeyIsNull() {
        assertNull(frigateSentence(alert(AlertLoc("jeedom.door", mapOf("label" to "car")))))
    }

    @Test
    fun noLocIsNull() {
        assertNull(frigateSentence(alert(null)))
    }

    @Test
    fun everyLabelMatchesItsRawName() {
        FrigateLabel.entries.forEach { assertEquals(it, frigateSentence(frigate("label" to it.raw))?.label) }
        assertEquals(
            listOf("person", "car", "truck", "bus", "motorcycle", "bicycle", "dog", "cat", "bird", "horse", "package", "face", "license_plate", "amazon", "dhl", "dpd", "fedex", "gls", "ups", "usps"),
            FrigateLabel.entries.map { it.raw },
        )
    }
}
