package com.gekkotron.nidoo.shared

import androidx.navigation3.runtime.NavKey
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.shared.tabs.MainTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellBackStackTest {
    @Test
    fun pushSkipsTheKeyOnTop() {
        val stack = mutableListOf<NavKey>(HomeKey)
        push(stack, SettingsKey)
        push(stack, SettingsKey)
        assertEquals(listOf<NavKey>(HomeKey, SettingsKey), stack)
    }

    @Test
    fun popOnlyPopsTheTopAndNeverTheRoot() {
        val stack = mutableListOf<NavKey>(HomeKey, SettingsKey)
        pop(stack, HomeKey)
        assertEquals(listOf<NavKey>(HomeKey, SettingsKey), stack)
        pop(stack, SettingsKey)
        assertEquals(listOf<NavKey>(HomeKey), stack)
        pop(stack, HomeKey)
        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    fun resetToRootDropsEverythingElse() {
        val stack = mutableListOf<NavKey>(HomeKey, SettingsKey, SettingsPageKey(SettingsPage.CONNECTION))
        resetToRoot(stack, OnboardingKey)
        assertEquals(listOf<NavKey>(OnboardingKey), stack)
    }

    @Test
    fun rootFollowsTheProfileAndTheNotificationStep() {
        val ready = ProfileState.Ready(ConnectionProfile.Demo)
        assertNull(rootFor(ProfileState.Loading, hasNotificationStep = true))
        assertEquals(OnboardingKey, rootFor(ProfileState.None, hasNotificationStep = true))
        assertEquals(OnboardingKey, rootFor(ProfileState.Locked, hasNotificationStep = false))
        assertEquals(RoomsKey, rootFor(ready.copy(roomsPending = true, notificationsPending = true), hasNotificationStep = true))
        assertEquals(RoomsKey, rootFor(ready.copy(roomsPending = true), hasNotificationStep = false))
        assertEquals(NotificationsKey, rootFor(ready.copy(notificationsPending = true), hasNotificationStep = true))
        assertEquals(HomeKey, rootFor(ready.copy(notificationsPending = true), hasNotificationStep = false))
        assertEquals(HomeKey, rootFor(ready, hasNotificationStep = true))
    }

    @Test
    fun energyTabSelectsOnceAndHomePopsIt() {
        val stack = mutableListOf<NavKey>(HomeKey)
        selectTab(stack, MainTab.ENERGY)
        assertEquals(listOf<NavKey>(HomeKey, EnergyKey), stack)
        selectTab(stack, MainTab.ENERGY)
        assertEquals(listOf<NavKey>(HomeKey, EnergyKey), stack)
        selectTab(stack, MainTab.HOME)
        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    fun historyHidesTheTabBar() {
        assertTrue(showsTabBar(HomeKey))
        assertTrue(showsTabBar(EnergyKey))
        assertFalse(showsTabBar(HistoryKey("x")))
        assertFalse(showsTabBar(SettingsKey))
    }

    @Test
    fun securityIsASideTab() {
        val stack = mutableListOf<NavKey>(HomeKey)
        selectTab(stack, MainTab.SECURITY)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey), stack)
        selectTab(stack, MainTab.SECURITY)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey), stack)
        selectTab(stack, MainTab.ENERGY)
        assertEquals(listOf<NavKey>(HomeKey, EnergyKey), stack)
        selectTab(stack, MainTab.SECURITY)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey), stack)
        selectTab(stack, MainTab.HOME)
        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    fun alertsHideTheTabBarAndBackReturnsToSecurity() {
        assertFalse(showsTabBar(AlertsKey))
        assertEquals(null, AlertsKey.mainTab())
        val stack = mutableListOf<NavKey>(HomeKey, SecurityKey)
        push(stack, AlertsKey)
        push(stack, AlertsKey)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey, AlertsKey), stack)
        pop(stack, AlertsKey)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey), stack)
    }

    @Test
    fun securityShowsTheTabBar() {
        assertTrue(showsTabBar(SecurityKey))
        assertEquals(MainTab.SECURITY, SecurityKey.mainTab())
    }

    @Test
    fun routinesIsASideTab() {
        val stack = mutableListOf<NavKey>(HomeKey)
        selectTab(stack, MainTab.AUTOMATIONS)
        assertEquals(listOf<NavKey>(HomeKey, AutomationsKey), stack)
        selectTab(stack, MainTab.SECURITY)
        assertEquals(listOf<NavKey>(HomeKey, SecurityKey), stack)
        selectTab(stack, MainTab.AUTOMATIONS)
        assertEquals(listOf<NavKey>(HomeKey, AutomationsKey), stack)
        selectTab(stack, MainTab.HOME)
        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    fun routinesShowsTheTabBar() {
        assertTrue(showsTabBar(AutomationsKey))
        assertEquals(MainTab.AUTOMATIONS, AutomationsKey.mainTab())
    }
}
