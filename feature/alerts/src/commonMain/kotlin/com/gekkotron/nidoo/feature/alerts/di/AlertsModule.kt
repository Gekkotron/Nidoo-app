package com.gekkotron.nidoo.feature.alerts.di

import com.gekkotron.nidoo.feature.alerts.presentation.AlertDetailViewModel
import com.gekkotron.nidoo.feature.alerts.presentation.AlertsViewModel
import com.gekkotron.nidoo.feature.alerts.presentation.RecentAlertsViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * Alerts' ViewModels. Each app supplies `AlertRepository`, `HistorySync`, `VideoCache`, `AlertReplies`,
 * `EntitySource` and `NotificationPermission`. `AlertsViewModel` is spelled out: its constructor has defaults.
 */
val alertsModule: Module = module {
    viewModel { AlertsViewModel(get()) }
    viewModelOf(::RecentAlertsViewModel)
    viewModelOf(::AlertDetailViewModel)
}
