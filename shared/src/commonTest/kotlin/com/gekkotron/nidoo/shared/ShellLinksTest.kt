package com.gekkotron.nidoo.shared

import androidx.navigation3.runtime.NavKey
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShellLinksTest {
    @Test
    fun linkActionFollowsTheRoot() {
        val alert = AppLink.Alert("a1")
        assertEquals(LinkAction.NONE, linkAction(HomeKey, null))
        assertEquals(LinkAction.OPEN, linkAction(HomeKey, alert))
        assertEquals(LinkAction.OPEN, linkAction(HomeKey, AppLink.History("t")))
        assertEquals(LinkAction.OPEN, linkAction(HomeKey, AppLink.Settings()))
        assertEquals(LinkAction.WAIT, linkAction(RoomsKey, alert))
        assertEquals(LinkAction.WAIT, linkAction(NotificationsKey, alert))
        assertEquals(LinkAction.WAIT, linkAction(RoomsKey, AppLink.Settings()))
        assertEquals(LinkAction.DROP, linkAction(OnboardingKey, alert))
        assertEquals(LinkAction.DROP, linkAction(OnboardingKey, AppLink.History("t")))
    }

    @Test
    fun eachLinkOpensItsScreen() {
        assertEquals(listOf<NavKey>(AlertDetailKey("a1")), linkDestinations(AppLink.Alert("a1")))
        assertEquals(listOf<NavKey>(HistoryKey("entity:t")), linkDestinations(AppLink.History("t")))
        assertEquals(listOf<NavKey>(SettingsKey), linkDestinations(AppLink.Settings()))
    }

    @Test
    fun aSettingsLinkWithAPageOpensThePageOverTheList() {
        assertEquals(
            listOf<NavKey>(SettingsKey, SettingsPageKey(SettingsPage.CONNECTION)),
            linkDestinations(AppLink.Settings(SettingsPage.CONNECTION)),
        )
    }

    @Test
    fun openedKeepsANewerLink() {
        val pending = PendingLinks()
        pending.open(AppLink.Alert("a"))
        pending.open(AppLink.Alert("b"))
        pending.opened(AppLink.Alert("a"))
        assertEquals(AppLink.Alert("b"), pending.link.value)
        pending.opened(AppLink.Alert("b"))
        assertNull(pending.link.value)
    }
}
