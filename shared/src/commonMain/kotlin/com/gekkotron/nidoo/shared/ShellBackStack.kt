package com.gekkotron.nidoo.shared

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.shared.tabs.MainTab
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

// The iOS shell's screens: the same key names as Android's NidooNavHost. Phase 6 merges the two hosts.
@Serializable
internal data object OnboardingKey : NavKey
@Serializable
internal data object RoomsKey : NavKey
@Serializable
internal data object HomeKey : NavKey
@Serializable
internal data object SettingsKey : NavKey

/** A Settings sub-page. */
@Serializable
internal data class SettingsPageKey(val page: SettingsPage) : NavKey
@Serializable
internal data object RoomOrderKey : NavKey
@Serializable
internal data object EnergyKey : NavKey
@Serializable
internal data object SecurityKey : NavKey
@Serializable
internal data object AutomationsKey : NavKey

/** History of one entity or the house; [target] is a `HistoryTarget.encode()` string. */
@Serializable
internal data class HistoryKey(val target: String) : NavKey

/** Every alert, from Security's "See all"; a full screen with its own back arrow, so no tab bar. */
@Serializable
internal data object AlertsKey : NavKey

/** The notification step of a new setup (shown on Android; iOS has no push yet). */
@Serializable
internal data object NotificationsKey : NavKey

/** The open-source licences list. */
@Serializable
internal data object LicencesKey : NavKey

/** One alert, opened from a notification or the alerts list. */
@Serializable
internal data class AlertDetailKey(val id: String) : NavKey

/** Saves and restores the back stack: every key is registered here, or it cannot be restored. */
internal val shellSavedState = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(OnboardingKey::class)
            subclass(RoomsKey::class)
            subclass(HomeKey::class)
            subclass(SettingsKey::class)
            subclass(SettingsPageKey::class)
            subclass(RoomOrderKey::class)
            subclass(EnergyKey::class)
            subclass(SecurityKey::class)
            subclass(AutomationsKey::class)
            subclass(HistoryKey::class)
            subclass(AlertsKey::class)
            subclass(NotificationsKey::class)
            subclass(LicencesKey::class)
            subclass(AlertDetailKey::class)
        }
    }
}

/** Energy, Security and Routines sit on top of Home, so back always returns to Home (the same rule as Android's side tabs). */
private val SIDE_TABS: Set<NavKey> = setOf(EnergyKey, SecurityKey, AutomationsKey)

/**
 * The saved profile picks the root: Loading → none yet; none or locked → onboarding; Ready → Rooms for a new setup, then the
 * notification step when the platform has one ([hasNotificationStep]), else Home.
 */
internal fun rootFor(profile: ProfileState, hasNotificationStep: Boolean): NavKey? = when (profile) {
    ProfileState.Loading -> null
    ProfileState.None, ProfileState.Locked -> OnboardingKey
    is ProfileState.Ready -> when {
        profile.roomsPending -> RoomsKey
        profile.notificationsPending && hasNotificationStep -> NotificationsKey
        else -> HomeKey
    }
}

/** Pushes [key] unless it is already on top (a double tap on the gear opens Settings once). */
internal fun push(stack: MutableList<NavKey>, key: NavKey) {
    if (stack.lastOrNull() != key) stack.add(key)
}

/** Pops [key] only while it is on top, and never the last entry (a double tap on a back arrow pops once). */
internal fun pop(stack: MutableList<NavKey>, key: NavKey) {
    if (stack.size > 1 && stack.lastOrNull() == key) stack.removeAt(stack.lastIndex)
}

/**
 * Makes [root] the only entry. The new root is added before the others go, so the stack is never empty and NavDisplay pops
 * the old entries, clearing their ViewModel stores.
 */
internal fun resetToRoot(stack: MutableList<NavKey>, root: NavKey) {
    if (stack.firstOrNull() == root) return
    stack.add(root)
    stack.removeAll { it != root }
}

internal fun selectTab(stack: MutableList<NavKey>, tab: MainTab) {
    if (tab == MainTab.HOME) {
        stack.removeAll { it in SIDE_TABS }
        return
    }
    val key = tab.key()
    if (stack.lastOrNull() == key) return
    stack.removeAll { it in SIDE_TABS }
    stack.add(key)
}

internal fun showsTabBar(top: NavKey?): Boolean = top == HomeKey || top == EnergyKey || top == SecurityKey || top == AutomationsKey

internal fun NavKey.mainTab(): MainTab? = when (this) {
    HomeKey -> MainTab.HOME
    EnergyKey -> MainTab.ENERGY
    SecurityKey -> MainTab.SECURITY
    AutomationsKey -> MainTab.AUTOMATIONS
    else -> null
}

internal fun MainTab.key(): NavKey = when (this) {
    MainTab.HOME -> HomeKey
    MainTab.ENERGY -> EnergyKey
    MainTab.SECURITY -> SecurityKey
    MainTab.AUTOMATIONS -> AutomationsKey
}
