package com.gekkotron.nidoo.shared

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import com.gekkotron.nidoo.alerts.demo.DemoAlertSeeder
import com.gekkotron.nidoo.alerts.sync.HistoryWiring
import com.gekkotron.nidoo.feature.alerts.di.alertsModule
import com.gekkotron.nidoo.feature.automations.di.automationsModule
import com.gekkotron.nidoo.feature.energy.di.energyModule
import com.gekkotron.nidoo.feature.history.di.historyModule
import com.gekkotron.nidoo.feature.home.di.homeModule
import com.gekkotron.nidoo.feature.onboarding.di.onboardingModule
import com.gekkotron.nidoo.feature.security.di.securityModule
import com.gekkotron.nidoo.feature.settings.di.settingsModule
import com.gekkotron.nidoo.feature.voice.di.voiceModule
import com.gekkotron.nidoo.shared.di.iosModule
import com.gekkotron.nidoo.shared.di.mainTabsModule
import com.gekkotron.nidoo.shared.di.sharedModule
import com.gekkotron.nidoo.transport.MqttClientPort
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration
import platform.UIKit.UIViewController

/**
 * Entry point for the iOS app (`MainViewControllerKt.MainViewController(mqttPortFactory:)` in Swift).
 * [mqttPortFactory] makes a new Swift MQTT client (CocoaMQTT) for each direct link (`PortMqttTransport`): the live
 * link and each connection test need their own connection.
 */
fun MainViewController(mqttPortFactory: () -> MqttClientPort): UIViewController {
    return ComposeUIViewController {
        KoinApplication(configuration = koinConfiguration { modules(iosModule(mqttPortFactory), sharedModule, onboardingModule, homeModule, settingsModule, energyModule, historyModule, securityModule, automationsModule, mainTabsModule, voiceModule, alertsModule) }) {
            // The alert history and the demo's alerts run for the app's life; both starts are idempotent.
            val history = koinInject<HistoryWiring>()
            val demo = koinInject<DemoAlertSeeder>()
            LaunchedEffect(Unit) {
                history.start()
                demo.start()
            }
            // The graph's one Coil loader: alert pictures and Home's media covers, on the alert disk cache.
            val loader = koinInject<ImageLoader>()
            setSingletonImageLoaderFactory { loader }
            NidooApp()
        }
    }
}
