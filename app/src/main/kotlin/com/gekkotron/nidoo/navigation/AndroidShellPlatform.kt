package com.gekkotron.nidoo.navigation

import android.content.Intent
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gekkotron.nidoo.R
import com.gekkotron.nidoo.data.AppPreferences
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.designsystem.permissions.AskForNotificationsOnLaunch
import com.gekkotron.nidoo.feature.onboarding.ui.NotificationsRoute
import com.gekkotron.nidoo.feature.settings.ui.AndroidSettingsPage
import com.gekkotron.nidoo.presence.WarnBackgroundDataOnLaunch
import com.gekkotron.nidoo.shared.ShellPlatform
import org.koin.compose.koinInject

/** What Home's mic opens on Android, addressed by class name as the old host did. */
private const val VOICE_ACTIVITY = "com.gekkotron.nidoo.feature.voice.VoiceActivity"

private val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * What Android adds to the shared shell: the notification step and the launch prompts (push alerts spec §7.5), the voice
 * activity, the licences report, the Android Settings pages, and system bars that follow the app's theme.
 */
@Composable
fun rememberAndroidShellPlatform(): ShellPlatform {
    val context = LocalContext.current
    val resources = LocalResources.current
    return remember(context, resources) {
        ShellPlatform(
            notificationsStep = { onDone -> NotificationsRoute(onDone = onDone) },
            onHomeRoot = { ready ->
                // Push alerts need the permission; the onboarding step only runs once, so a launch on Home still asks while it is missing.
                if (ready.profile is ConnectionProfile.Direct) AskForNotificationsOnLaunch()
                // Presence away events wait for Wi-Fi while background data is blocked; say so at every launch until it is fixed.
                val presence by koinInject<AppPreferences>().presence.collectAsStateWithLifecycle()
                WarnBackgroundDataOnLaunch(presence)
            },
            openVoice = { context.startActivity(Intent().setClassName(context, VOICE_ACTIVITY)) },
            licencesJson = { resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() } },
            settingsPage = { page, snackbar -> AndroidSettingsPage(page, snackbar) },
            systemBars = { dark ->
                // The bar icons follow the chosen theme, not the system one (the default style would).
                val activity = LocalActivity.current as? ComponentActivity
                DisposableEffect(activity, dark) {
                    activity?.enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                        navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                    )
                    onDispose {}
                }
            },
        )
    }
}
