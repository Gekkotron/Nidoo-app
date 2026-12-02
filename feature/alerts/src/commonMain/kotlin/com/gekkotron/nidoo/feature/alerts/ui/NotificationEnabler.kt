package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable

/**
 * "Turn on" for notifications: the permission prompt or the settings on Android, then [onResult]. iOS has no push
 * (spec §3), so there it does nothing.
 */
@Composable
internal expect fun rememberTurnOnNotifications(onResult: () -> Unit): () -> Unit
