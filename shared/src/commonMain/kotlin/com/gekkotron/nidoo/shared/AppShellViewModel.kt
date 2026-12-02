package com.gekkotron.nidoo.shared

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gekkotron.nidoo.connection.EntitySourceSession
import com.gekkotron.nidoo.connection.routeChoice
import com.gekkotron.nidoo.connection.toPreference
import com.gekkotron.nidoo.data.AppPreferences
import com.gekkotron.nidoo.data.ProfileRepository
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.designsystem.ThemeChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import com.gekkotron.nidoo.transport.Route
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shell's root state: the saved profile picks the screen, the stored theme styles it, a tapped notification or widget
 * waits in [pendingLink] until the host shows it, and "Set up again" returns to onboarding.
 */
class AppShellViewModel(
    private val profiles: ProfileRepository,
    preferences: AppPreferences,
    private val sources: EntitySourceSession,
    private val cleanup: SetUpAgainHook,
    private val links: PendingLinks,
    private val notificationStep: NotificationStepHook,
) : ViewModel() {
    val profile: StateFlow<ProfileState> = profiles.state

    /** The theme picked on this phone; null until the store has loaded (settings spec §3.2). */
    val theme: StateFlow<ThemeChoice?> = preferences.theme
        .map { it?.toChoice() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, preferences.theme.value?.toChoice())

    /** The link sheet's route row; null hides it (no gateway in the profile). */
    val route: StateFlow<Route?> =
        combine(profiles.state, profiles.route, ::routeChoice).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** A notification or widget tap waiting for the host to show it (push alerts spec §7.3, widgets spec §2.3). */
    val pendingLink: StateFlow<AppLink?> = links.link

    /** Rebuilds the transport for the new route; the discovery source and the house on screen stay. */
    fun setRoute(route: Route) {
        viewModelScope.launch { profiles.setRoute(route.toPreference()) }
    }

    /** The host showed (or dropped) [link]; a newer link that arrived meanwhile stays pending. */
    fun linkOpened(link: AppLink) = links.opened(link)

    fun finishRooms() {
        viewModelScope.launch { profiles.finishRooms() }
    }

    /** The notification step was answered, skipped, or not shown: leave it, then run the platform's hook (push alerts spec §7.5). */
    fun finishNotifications() {
        viewModelScope.launch {
            try {
                profiles.finishNotifications()
            } finally {
                // A failed write must not skip the hook (Android registers for push), and neither must a cleared ViewModel.
                withContext(NonCancellable) { notificationStep.run() }
            }
        }
    }

    /**
     * Forgets the profile. [cleanup] runs first, while the profile is still there (best effort: a failure never keeps the
     * profile). The transport closes, the discovery source is dropped (the next profile may be an equal one, such as the
     * demo again, and must start from an empty house), and the app returns to onboarding.
     */
    fun setUpAgain() {
        viewModelScope.launch {
            try {
                cleanup.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Best effort: the profile is forgotten anyway.
            }
            profiles.clear()
            sources.reset()
        }
    }
}
