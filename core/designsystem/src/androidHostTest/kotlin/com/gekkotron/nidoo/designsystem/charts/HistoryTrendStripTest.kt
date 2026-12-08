package com.gekkotron.nidoo.designsystem.charts

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.designsystem.NidooTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class HistoryTrendStripTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a loaded trend shows its label and opens the history on tap`() {
        var opened = 0
        compose.setContent {
            NidooTheme {
                HistoryTrendStrip(key = "ballon", load = { SparkSeries(listOf(50.0, 52.0, 51.0), step = false) }, label = "Last 24 hours", contentDescription = "Tank, last 24 hours", onClick = { opened++ })
            }
        }
        compose.onNodeWithText("Last 24 hours", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Tank, last 24 hours").assertHasClickAction().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `a placeholder shows while loading and the strip goes away when there is no trend`() {
        val answer = CompletableDeferred<SparkSeries?>()
        compose.setContent {
            NidooTheme { HistoryTrendStrip(key = "ballon", load = { answer.await() }, label = "Last 24 hours", contentDescription = "trend", onClick = {}) }
        }
        compose.onNodeWithTag(TREND_PLACEHOLDER_TAG).assertExists()
        answer.complete(null)
        compose.waitForIdle()
        compose.onNodeWithTag(TREND_PLACEHOLDER_TAG).assertDoesNotExist()
        compose.onNodeWithText("Last 24 hours", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the history icon button carries its label`() {
        var opened = 0
        compose.setContent { NidooTheme { HistoryIconButton(onClick = { opened++ }, contentDescription = "History") } }
        compose.onNodeWithContentDescription("History").assertHasClickAction().performClick()
        assertEquals(1, opened)
    }
}
