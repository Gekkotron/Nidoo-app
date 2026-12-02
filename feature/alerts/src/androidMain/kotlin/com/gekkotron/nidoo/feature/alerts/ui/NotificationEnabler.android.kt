package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import com.gekkotron.nidoo.designsystem.permissions.rememberNotificationEnabler

@Composable
internal actual fun rememberTurnOnNotifications(onResult: () -> Unit): () -> Unit = rememberNotificationEnabler(onResult)
