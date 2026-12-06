package com.gekkotron.nidoo.shared

import androidx.navigation3.runtime.NavKey
import com.gekkotron.nidoo.feature.history.HistoryTarget
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What a tapped notification or widget asks the app to show (push alerts spec §5.2, widgets spec §2.3). */
sealed interface AppLink {
    data class Alert(val id: String) : AppLink

    data class History(val entityId: String) : AppLink

    /** Settings, opened on [page] when the link names one (`nidoo://settings/connection`). */
    data class Settings(val page: SettingsPage? = null) : AppLink
}

/** The link waiting to be shown; the platform entry points [open] it and the host calls [opened] once it has landed. */
class PendingLinks {
    private val pending = MutableStateFlow<AppLink?>(null)
    val link: StateFlow<AppLink?> = pending

    fun open(link: AppLink) {
        pending.value = link
    }

    /** Clears [link] only if it is still the pending one, so a newer link that arrived meanwhile is kept. */
    fun opened(link: AppLink) {
        pending.compareAndSet(link, null)
    }
}

internal enum class LinkAction { NONE, OPEN, DROP, WAIT }

/** Where a link may land: only on Home (Rooms and the notification step come first; onboarding has no house). */
internal fun linkAction(root: NavKey, pending: AppLink?): LinkAction = when {
    pending == null -> LinkAction.NONE
    root == HomeKey -> LinkAction.OPEN
    root == OnboardingKey -> LinkAction.DROP
    else -> LinkAction.WAIT
}

/** The screens a link opens, bottom first: a Settings page sits over the Settings list so back returns to the list. */
internal fun linkDestinations(link: AppLink): List<NavKey> = when (link) {
    is AppLink.Alert -> listOf(AlertDetailKey(link.id))
    is AppLink.History -> listOf(HistoryKey(HistoryTarget.Entity(link.entityId).encode()))
    is AppLink.Settings -> listOfNotNull(SettingsKey, link.page?.let(::SettingsPageKey))
}
