package com.gekkotron.nidoo.shared

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.feature.settings.ui.VoiceSettingsPage

/**
 * What a platform adds to the shared shell; the defaults are the iOS app.
 *
 * - [notificationsStep]: the notification step of a new setup, shown after Rooms; it calls `onDone` once answered. Null
 *   skips the step (the shell closes it without showing it).
 * - [onHomeRoot]: runs while Home is the root (Android: the launch prompts for notifications and background data).
 * - [openVoice]: what Home's mic opens; null shows the shell's voice overlay.
 * - [licencesJson]: the AboutLibraries report behind Settings › About › licences; null hides the row.
 * - [settingsPage]: the platform's Settings pages (Voice on iOS; Notifications, Presence and Voice on Android).
 * - [systemBars]: styles the system bars for the app's theme, dark or light.
 */
@Immutable
class ShellPlatform(
    val notificationsStep: (@Composable (onDone: () -> Unit) -> Unit)? = null,
    val onHomeRoot: @Composable (ProfileState.Ready) -> Unit = {},
    val openVoice: (() -> Unit)? = null,
    val licencesJson: (() -> String)? = null,
    val settingsPage: @Composable (SettingsPage, SnackbarHostState) -> Unit = { page, snackbar ->
        if (page == SettingsPage.VOICE) VoiceSettingsPage(snackbar)
    },
    val systemBars: @Composable (dark: Boolean) -> Unit = {},
)
