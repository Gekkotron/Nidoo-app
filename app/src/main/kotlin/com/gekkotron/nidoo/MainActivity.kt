package com.gekkotron.nidoo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gekkotron.nidoo.alerts.demo.DemoAlertSeeder
import com.gekkotron.nidoo.navigation.rememberAndroidShellPlatform
import com.gekkotron.nidoo.shared.NidooApp
import com.gekkotron.nidoo.shared.PendingLinks
import dagger.hilt.android.AndroidEntryPoint
import org.koin.android.ext.android.inject
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** The shell's pending link (a Koin single): it outlives this activity, so a link tapped before a rotation still opens. */
    private val links: PendingLinks by inject()

    @Inject
    lateinit var demoAlerts: DemoAlertSeeder

    override fun onStart() {
        super.onStart()
        // Every return to the app, throttled by UpdateCheckGate (release only; a no-op in debug).
        TesterUpdates.check(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        demoAlerts.start() // idempotent: only the first activity starts the seeder
        if (savedInstanceState == null) {
            // A rotation re-delivers the same intent: only a fresh launch is a tap on a notification.
            handleIntent(intent)
        }
        setContent { NidooApp(rememberAndroidShellPlatform()) }
    }

    /** `singleTop`: a tap on a notification while the app is open arrives here. Public so tests can deliver one. */
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        DeepLinks.linkToOpen(intent)?.let(links::open)
    }
}
