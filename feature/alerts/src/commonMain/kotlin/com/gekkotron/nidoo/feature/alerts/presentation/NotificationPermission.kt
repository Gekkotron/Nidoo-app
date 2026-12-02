package com.gekkotron.nidoo.feature.alerts.presentation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Whether the system notifications are off for the app. Android answers from the push status; iOS has no push. */
interface NotificationPermission {
    val off: Flow<Boolean>

    /** The permission may have changed in the system settings while the app was away. */
    fun refresh()
}

/** iOS: no push, so no banner. */
object NoNotificationPermission : NotificationPermission {
    override val off: Flow<Boolean> = flowOf(false)

    override fun refresh() = Unit
}
