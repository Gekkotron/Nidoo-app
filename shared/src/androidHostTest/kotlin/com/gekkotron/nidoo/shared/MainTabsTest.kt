package com.gekkotron.nidoo.shared

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.ThemeChoice
import com.gekkotron.nidoo.shared.tabs.MainTab
import com.gekkotron.nidoo.shared.tabs.MainTabBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The tab bar's taps and the back-stack cases ShellBackStackTest doesn't cover. */
@RunWith(AndroidJUnit4::class)
class MainTabsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a settings page pushes over Settings and pops back to it`() {
        val stack = mutableListOf<NavKey>(HomeKey, SettingsKey)
        push(stack, SettingsPageKey(SettingsPage.VOICE))
        assertEquals(listOf<NavKey>(HomeKey, SettingsKey, SettingsPageKey(SettingsPage.VOICE)), stack)
        pop(stack, SettingsPageKey(SettingsPage.VOICE))
        assertEquals(listOf<NavKey>(HomeKey, SettingsKey), stack)
    }

    @Test
    fun `pop ignores a key that is not on top`() {
        val stack = mutableListOf<NavKey>(HomeKey, SettingsKey, RoomOrderKey)
        pop(stack, SettingsKey)
        assertEquals(listOf<NavKey>(HomeKey, SettingsKey, RoomOrderKey), stack)
    }

    @Test
    fun `tab bar only on the main tabs`() {
        assertTrue(showsTabBar(HomeKey))
        assertTrue(showsTabBar(EnergyKey))
        assertTrue(showsTabBar(SecurityKey))
        assertFalse(showsTabBar(OnboardingKey))
        assertFalse(showsTabBar(RoomsKey))
        assertFalse(showsTabBar(null))
    }

    @Test
    fun `tapping energy selects it`() {
        val picked = mutableListOf<NavKey>()
        compose.setContent { NidooTheme(ThemeChoice.NIGHT_GLASS) { MainTabBar(tabs = ALL_TABS, selected = MainTab.HOME, onSelect = { picked += it.key() }) } }
        compose.onNodeWithText("Energy").performClick()
        assertEquals(listOf<NavKey>(EnergyKey), picked)
    }

    @Test
    fun `a restored stack on the same root is kept`() {
        val stack = mutableListOf<NavKey>(HomeKey, EnergyKey)
        resetToRoot(stack, HomeKey)
        assertEquals(listOf<NavKey>(HomeKey, EnergyKey), stack)
    }

    @Test
    fun `tapping security selects it`() {
        val picked = mutableListOf<NavKey>()
        compose.setContent { NidooTheme(ThemeChoice.NIGHT_GLASS) { MainTabBar(tabs = ALL_TABS, selected = MainTab.HOME, onSelect = { picked += it.key() }) } }
        compose.onNodeWithText("Security").performClick()
        assertEquals(listOf<NavKey>(SecurityKey), picked)
    }

    @Test
    fun `the Alerts screen and the alert sheet have no tab bar`() {
        assertEquals(false, showsTabBar(AlertsKey))
        assertEquals(false, showsTabBar(AlertDetailKey("a1")))
    }

    @Test
    fun mainTabRoundTripsThroughItsKey() {
        MainTab.entries.forEach { assertEquals(it, it.key().mainTab()) }
        assertEquals(null, SettingsKey.mainTab())
    }
}

private val ALL_TABS = MainTab.entries
