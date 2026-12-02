package com.gekkotron.nidoo.feature.alerts

import com.gekkotron.nidoo.feature.alerts.presentation.NotificationPermission
import kotlinx.coroutines.flow.MutableStateFlow

class FakeNotificationPermission(initiallyOff: Boolean = false) : NotificationPermission {
    override val off = MutableStateFlow(initiallyOff)
    var refreshes = 0

    override fun refresh() {
        refreshes++
    }
}
