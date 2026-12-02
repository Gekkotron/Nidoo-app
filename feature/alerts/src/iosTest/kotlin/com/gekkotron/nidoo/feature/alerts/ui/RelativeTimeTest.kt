package com.gekkotron.nidoo.feature.alerts.ui

import com.gekkotron.nidoo.format.formatLocale
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class RelativeTimeTest {
    private val now = Instant.parse("2026-10-07T12:00:00Z")

    @Test
    fun fiveMinutesAgoInEnglish() {
        val text = relativeTime(now - 5.minutes, now, formatLocale("en-US")).plainSpaces()
        assertTrue("5 min" in text && "ago" in text, text)
    }

    @Test
    fun fiveMinutesAgoInFrench() {
        val text = relativeTime(now - 5.minutes, now, formatLocale("fr-FR")).plainSpaces()
        assertTrue("il y a 5 min" in text, text)
    }

    /** CLDR puts no-break spaces in French ("5\u00A0min"); compare the words, not the space kind. */
    private fun String.plainSpaces(): String = replace('\u00A0', ' ').replace('\u202F', ' ')
}
