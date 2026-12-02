package com.gekkotron.nidoo.di

import com.gekkotron.nidoo.feature.alerts.presentation.NotificationPermission
import com.gekkotron.nidoo.push.PushStatus
import com.gekkotron.nidoo.push.PushStatusSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Android: notifications are off when the push status says so. */
class PushNotificationPermission(private val status: PushStatusSource) : NotificationPermission {
    override val off: Flow<Boolean> = status.status.map { it == PushStatus.NotificationsOff }

    override fun refresh() = status.refresh()
}
