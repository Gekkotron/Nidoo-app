package com.gekkotron.nidoo.feature.alerts.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.sync.HistorySync
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class RecentAlertsUi(val alerts: List<Alert> = emptyList(), val notificationsOff: Boolean = false)

/** The Security tab's section: the five newest alarm, security and camera alerts (push alerts spec §7.1). */
class RecentAlertsViewModel(
    repository: AlertRepository,
    private val notifications: NotificationPermission,
    private val history: HistorySync,
) : ViewModel() {
    val state: StateFlow<RecentAlertsUi> = combine(repository.recent(CHANNELS, LIMIT), notifications.off) { alerts, off ->
        RecentAlertsUi(alerts, off)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecentAlertsUi())

    /** Alerts that arrived through the retained history and have not been announced yet. */
    val catchUp: StateFlow<Int> = history.catchUp

    fun acknowledgeCatchUp() = history.acknowledge()

    /** The permission may have changed in the system settings while the app was away. */
    fun refreshPermission() = notifications.refresh()

    private companion object {
        val CHANNELS = setOf(AlertChannel.ALARM, AlertChannel.SECURITY, AlertChannel.CAMERA)
        const val LIMIT = 5
    }
}
