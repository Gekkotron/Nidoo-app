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
import kotlinx.coroutines.flow.SharingStarted
import com.gekkotron.nidoo.transport.Route
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The iOS app's root state (the Android `AppViewModel` without push, links or presence): the saved profile picks the
 * screen, the stored theme styles it, and "Set up again" returns to onboarding.
 */
class AppShellViewModel(
    private val profiles: ProfileRepository,
    preferences: AppPreferences,
    private val sources: EntitySourceSession,
    private val cleanup: SetUpAgainHook,
) : ViewModel() {
    val profile: StateFlow<ProfileState> = profiles.state

    /** The theme picked on this phone; null until the store has loaded (settings spec §3.2). */
    val theme: StateFlow<ThemeChoice?> = preferences.theme
        .map { it?.toChoice() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, preferences.theme.value?.toChoice())

    /** The link sheet's route row; null hides it (no gateway in the profile). */
    val route: StateFlow<Route?> =
        combine(profiles.state, profiles.route, ::routeChoice).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Rebuilds the transport for the new route; the discovery source and the house on screen stay. */
    fun setRoute(route: Route) {
        viewModelScope.launch { profiles.setRoute(route.toPreference()) }
    }

    fun finishRooms() {
        viewModelScope.launch { profiles.finishRooms() }
    }

    /** iOS has no push (spec §3), so the notification step is closed without being shown. */
    fun finishNotifications() {
        viewModelScope.launch { profiles.finishNotifications() }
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
