package com.gekkotron.nidoo

import android.content.Intent
import android.net.Uri
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.shared.AppLink

/** `nidoo://alert/<id>` (every alert notification), `nidoo://history/<entity id>` and `nidoo://settings[/<page>]` (widgets, voice). */
object DeepLinks {
    fun link(uri: Uri?): AppLink? {
        if (uri == null || uri.scheme != "nidoo") return null
        // pathSegments are already decoded.
        val first = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
        return when (uri.host) {
            "alert" -> first?.let(AppLink::Alert)
            "history" -> first?.let(AppLink::History)
            "settings" -> AppLink.Settings(first?.let { seg -> SettingsPage.entries.find { it.name.equals(seg, ignoreCase = true) } })
            else -> null
        }
    }

    /** The link a fresh tap asks for; a relaunch from Recents re-delivers the old launch intent and must not replay it. */
    fun linkToOpen(intent: Intent?): AppLink? {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return link(intent.data)
    }

    fun alertId(uri: Uri?): String? = (link(uri) as? AppLink.Alert)?.id

    fun alertToOpen(intent: Intent?): String? = (linkToOpen(intent) as? AppLink.Alert)?.id
}
