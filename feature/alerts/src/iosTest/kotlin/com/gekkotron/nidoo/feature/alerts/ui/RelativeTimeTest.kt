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
        val text = relativeTime(now - 5.minutes, now, formatLocale("en-US"))
        assertTrue("5" in text && "min" in text, text)
    }

    @Test
    fun fiveMinutesAgoInFrench() {
        val text = relativeTime(now - 5.minutes, now, formatLocale("fr-FR"))
        assertTrue("5" in text && "min" in text, text)
    }
}
