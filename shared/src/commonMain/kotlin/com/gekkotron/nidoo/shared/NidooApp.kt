package com.gekkotron.nidoo.shared

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.designsystem.NidooBackground
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.ThemeChoice
import com.gekkotron.nidoo.feature.voice.VoicePermissions
import com.gekkotron.nidoo.feature.voice.ui.VoiceRoute
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * The app (spec §7.6): onboarding until a profile is saved, then the Rooms step for a new setup, then the platform's
 * notification step if it has one, then Home and the tabs. [platform] adds what one platform has and the other lacks.
 */
private val DefaultShellPlatform = ShellPlatform()

@Composable
fun NidooApp(platform: ShellPlatform = DefaultShellPlatform, shell: AppShellViewModel = koinViewModel()) {
    val theme by shell.theme.collectAsStateWithLifecycle()
    val profile by shell.profile.collectAsStateWithLifecycle()
    // The bar icons follow the chosen theme, not the system one.
    val dark = when (theme) {
        ThemeChoice.NIGHT_GLASS -> true
        ThemeChoice.IVOIRE -> false
        ThemeChoice.SYSTEM, null -> isSystemInDarkTheme()
    }
    platform.systemBars(dark)
    NidooTheme(theme ?: ThemeChoice.SYSTEM) {
        // Until the preferences have loaded only the background is drawn, so nothing flashes in the wrong theme.
        NidooBackground(Modifier.fillMaxSize()) {
            // Loading and a null theme occur only before the first load (stateIn seeds), so once the screens show, they and the back stack never leave composition.
            val p = profile
            val root = rootFor(p, hasNotificationStep = platform.notificationsStep != null)
            if (theme != null && root != null) {
                // Without a step to show (iOS has no push, spec §3), the notification step is closed without being shown.
                if (platform.notificationsStep == null && (p as? ProfileState.Ready)?.notificationsPending == true) {
                    LaunchedEffect(Unit) { shell.finishNotifications() }
                }
                NidooNavHost(shell, root, p, platform)
            }
        }
    }
}

/**
 * The voice sheet over the current screen. It owns its ViewModel store, so every opening starts a new session, and
 * clears the store when it leaves (VoiceRoute ends the session on dispose, which also frees the recognizer's handler).
 */
@Composable
internal fun VoiceOverlay(onClose: () -> Unit, onOpenSettings: () -> Unit) {
    val store = remember { ViewModelStore() }
    DisposableEffect(store) {
        onDispose {
            store.clear() // VoiceRoute's cancel and onCleared have run: the audio session is idle and can be released
            onVoiceClosed()
        }
    }
    val owner = remember(store) { object : ViewModelStoreOwner { override val viewModelStore = store } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        VoiceRoute(onClose = onClose, onOpenSettings = onOpenSettings, permissions = koinInject<VoicePermissions>())
    }
}
