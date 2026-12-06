package com.gekkotron.nidoo.di

import android.app.Application
import com.gekkotron.nidoo.SetUpAgainCleanup
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.media.VideoCache
import com.gekkotron.nidoo.alerts.reply.AlertReplies
import com.gekkotron.nidoo.alerts.sync.HistorySync
import com.gekkotron.nidoo.assist.AssistClient
import com.gekkotron.nidoo.climate.ClimateRepository
import com.gekkotron.nidoo.connection.ConnectionTester
import com.gekkotron.nidoo.connection.EntitySourceSession
import com.gekkotron.nidoo.dashboards.DashboardsRepository
import com.gekkotron.nidoo.data.AppPreferences
import com.gekkotron.nidoo.data.ProfileRepository
import com.gekkotron.nidoo.feature.alerts.di.alertsModule
import com.gekkotron.nidoo.feature.alerts.presentation.NotificationPermission
import com.gekkotron.nidoo.feature.automations.di.automationsModule
import com.gekkotron.nidoo.feature.energy.di.energyModule
import com.gekkotron.nidoo.feature.history.di.historyModule
import com.gekkotron.nidoo.feature.home.di.homeModule
import com.gekkotron.nidoo.feature.onboarding.di.onboardingModule
import com.gekkotron.nidoo.feature.security.di.securityModule
import com.gekkotron.nidoo.feature.settings.di.androidSettingsModule
import com.gekkotron.nidoo.feature.settings.di.settingsModule
import com.gekkotron.nidoo.feature.voice.di.androidVoiceModule
import com.gekkotron.nidoo.feature.voice.di.voiceModule
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.history.HistoryClient
import com.gekkotron.nidoo.push.PushRegistrar
import com.gekkotron.nidoo.push.PushStatusSource
import com.gekkotron.nidoo.push.ReplyQueue
import com.gekkotron.nidoo.push.ReplyQueueAlertReplies
import com.gekkotron.nidoo.shared.NotificationStepHook
import com.gekkotron.nidoo.shared.SetUpAgainHook
import com.gekkotron.nidoo.shared.di.mainTabsModule
import com.gekkotron.nidoo.shared.di.sharedModule
import com.gekkotron.nidoo.source.EntitySource
import com.gekkotron.nidoo.transport.MqttTransport
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * What Hilt hands over to Koin while the two coexist (iOS spec §9). The common ViewModels that move to Koin in
 * Phase 4 get their dependencies from here on Android and from the iOS Koin module on iOS.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface KoinBridgeEntryPoint {
    fun profiles(): ProfileRepository
    fun preferences(): AppPreferences
    fun entitySource(): EntitySource
    fun connectionTester(): ConnectionTester
    fun historyClient(): HistoryClient
    fun dashboards(): DashboardsRepository
    fun flows(): FlowsRepository
    fun climate(): ClimateRepository
    fun transport(): MqttTransport
    fun pushStatus(): PushStatusSource
    fun assistClient(): AssistClient
    fun alertRepository(): AlertRepository
    fun historySync(): HistorySync
    fun videoCache(): VideoCache
    fun replyQueue(): ReplyQueue
    fun entitySourceSession(): EntitySourceSession
    fun setUpAgainCleanup(): SetUpAgainCleanup
    fun pushRegistrar(): PushRegistrar
}

/** Each type is a factory that asks Hilt, so Hilt keeps owning the lifetimes (EntitySource is unscoped there). */
fun hiltBridgeModule(bridge: KoinBridgeEntryPoint): Module = module {
    factory { bridge.profiles() }
    factory { bridge.preferences() }
    factory { bridge.entitySource() }
    factory { bridge.connectionTester() }
    factory { bridge.historyClient() }
    factory { bridge.dashboards() }
    factory { bridge.flows() }
    factory { bridge.climate() }
    factory { bridge.transport() }
    factory { bridge.pushStatus() }
    factory { bridge.assistClient() }
    factory { bridge.alertRepository() }
    factory { bridge.historySync() }
    factory { bridge.videoCache() }
    factory { bridge.replyQueue() }
    factory<AlertReplies> { ReplyQueueAlertReplies(bridge.replyQueue()) }
    factory<NotificationPermission> { PushNotificationPermission(bridge.pushStatus()) }
    factory { bridge.entitySourceSession() }
    // The shell's hooks (AppShellViewModel): the push and widget cleanup before "Set up again", and push registration
    // once the notification step is answered (push alerts spec §5.4, §7.5).
    factory<SetUpAgainHook> { SetUpAgainHook { bridge.setUpAgainCleanup().run() } }
    factory<NotificationStepHook> { NotificationStepHook { bridge.pushRegistrar().request() } }
}

/** Starts (or restarts, if a previous Application in this process started it) the app's Koin graph. */
fun startNidooKoin(app: Application, bridge: KoinBridgeEntryPoint) {
    stopKoin()
    startKoin {
        androidContext(app)
        modules(hiltBridgeModule(bridge), onboardingModule, homeModule, energyModule, securityModule, automationsModule, historyModule, settingsModule, androidSettingsModule, voiceModule, androidVoiceModule, mainTabsModule, alertsModule, sharedModule)
    }
}
