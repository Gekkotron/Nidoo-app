package com.gekkotron.nidoo.shared.di

import coil3.ImageLoader
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.AlertsCleanup
import com.gekkotron.nidoo.alerts.reply.AlertReplies
import com.gekkotron.nidoo.alerts.demo.DemoAlertSeeder
import com.gekkotron.nidoo.alerts.media.MediaSource
import com.gekkotron.nidoo.alerts.sync.HistoryWiring
import com.gekkotron.nidoo.climate.ClimateRepository
import com.gekkotron.nidoo.connection.ConnectionTester
import com.gekkotron.nidoo.connection.EntitySourceSession
import com.gekkotron.nidoo.dashboards.DashboardsRepository
import com.gekkotron.nidoo.feature.alerts.di.alertsModule
import com.gekkotron.nidoo.feature.alerts.presentation.AlertDetailViewModel
import com.gekkotron.nidoo.feature.alerts.presentation.AlertsViewModel
import com.gekkotron.nidoo.feature.alerts.presentation.RecentAlertsViewModel
import com.gekkotron.nidoo.feature.alerts.presentation.NotificationPermission
import com.gekkotron.nidoo.feature.energy.di.energyModule
import com.gekkotron.nidoo.feature.energy.presentation.EnergyViewModel
import com.gekkotron.nidoo.feature.history.di.historyModule
import com.gekkotron.nidoo.feature.history.presentation.HistoryViewModel
import com.gekkotron.nidoo.feature.home.di.homeModule
import com.gekkotron.nidoo.feature.onboarding.di.onboardingModule
import com.gekkotron.nidoo.feature.home.presentation.LabelText
import com.gekkotron.nidoo.feature.automations.di.automationsModule
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsViewModel
import com.gekkotron.nidoo.feature.security.di.securityModule
import com.gekkotron.nidoo.feature.security.presentation.SecurityViewModel
import com.gekkotron.nidoo.feature.settings.di.settingsModule
import com.gekkotron.nidoo.feature.settings.presentation.PlatformSettings
import com.gekkotron.nidoo.feature.settings.presentation.SettingsViewModel
import com.gekkotron.nidoo.feature.settings.rooms.RoomOrderViewModel
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.history.HistoryClient
import com.gekkotron.nidoo.shared.AppShellViewModel
import com.gekkotron.nidoo.shared.NotificationStepHook
import com.gekkotron.nidoo.shared.PendingLinks
import com.gekkotron.nidoo.shared.SetUpAgainHook
import com.gekkotron.nidoo.shared.tabs.MainTabsViewModel
import com.gekkotron.nidoo.transport.MqttClientPort
import com.gekkotron.nidoo.transport.MqttPortListener
import com.gekkotron.nidoo.transport.TransportSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import kotlin.test.Test

class IosModuleTest {
    private object NoopPort : MqttClientPort {
        override fun connect(spec: TransportSpec.Direct, listener: MqttPortListener) = Unit
        override fun subscribe(filters: List<String>, qos: Int, done: (error: String?) -> Unit) = done(null)
        override fun unsubscribe(filters: List<String>, done: (error: String?) -> Unit) = done(null)
        override fun publish(topic: String, payload: ByteArray, qos: Int, retain: Boolean, done: (error: String?) -> Unit) = done(null)
        override fun disconnect() = Unit
    }

    /**
     * Builds the graph, runs [block], then stops the graph's scope and waits for it: the DataStores only let go of
     * their files once that scope has ended, and the next test's graph opens the same files.
     */
    private fun graph(vararg modules: Module, block: (Koin) -> Unit) {
        val app = koinApplication { modules(*modules) }
        try {
            block(app.koin)
        } finally {
            runBlocking { app.koin.get<CoroutineScope>().coroutineContext.job.cancelAndJoin() }
            app.close()
        }
    }

    @Test
    fun iosGraphResolves() {
        graph(iosModule { NoopPort }, sharedModule, onboardingModule, homeModule, settingsModule, energyModule, historyModule, securityModule, automationsModule, mainTabsModule, alertsModule) { koin ->
            koin.get<EntitySourceSession>()
            koin.get<HistoryClient>()
            koin.get<FlowsRepository>()
            koin.get<DashboardsRepository>()
            koin.get<ClimateRepository>()
            koin.get<LabelText>()
            koin.get<ConnectionTester>()
            koin.get<AppShellViewModel>()
            koin.get<PendingLinks>()
            koin.get<SettingsViewModel>()
            koin.get<RoomOrderViewModel>()
            koin.get<PlatformSettings>()
            koin.get<EnergyViewModel>()
            koin.get<HistoryViewModel>()
            koin.get<SecurityViewModel>()
            koin.get<AutomationsViewModel>()
            koin.get<MainTabsViewModel>()
            koin.get<AlertsViewModel>()
            koin.get<RecentAlertsViewModel>()
            koin.get<AlertDetailViewModel>()
        }
    }

    @Test
    fun alertsGraphResolves() {
        graph(iosModule { NoopPort }) { koin ->
            koin.get<AlertRepository>()
            koin.get<HistoryWiring>()
            koin.get<DemoAlertSeeder>()
            koin.get<MediaSource>()
            koin.get<SetUpAgainHook>()
            koin.get<NotificationStepHook>()
        }
    }

    @Test
    fun alertScreensResolve() {
        graph(iosModule { NoopPort }, alertsModule) { koin ->
            koin.get<ImageLoader>()
            koin.get<AlertsCleanup>()
            koin.get<AlertReplies>()
            koin.get<NotificationPermission>()
            koin.get<SetUpAgainHook>()
        }
    }
}
