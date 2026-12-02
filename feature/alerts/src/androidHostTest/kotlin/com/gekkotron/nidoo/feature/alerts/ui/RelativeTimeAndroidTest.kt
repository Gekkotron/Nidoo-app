package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.format.formatLocale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class RelativeTimeAndroidTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = Instant.parse("2026-10-07T12:00:00Z")
    private val english = formatLocale("en-US")

    private fun assertShows(then: Instant, expected: String) {
        compose.setContent { Text(alertTime(then, now)) }
        compose.onNodeWithText(expected).assertExists()
    }

    @Test
    fun `under a minute is just now`() = assertShows(now - 30.seconds, "Just now")

    @Test
    fun `a clock that is a little ahead is just now too`() = assertShows(now + 20.seconds, "Just now")

    @Test
    fun `minutes and hours are relative`() {
        assertTrue("2" in relativeTime(now - 2.minutes, now, english))
        assertTrue("3" in relativeTime(now - 3.hours, now, english))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `the words follow the locale`() = assertShows(now - 5.seconds, "À l'instant")
}
