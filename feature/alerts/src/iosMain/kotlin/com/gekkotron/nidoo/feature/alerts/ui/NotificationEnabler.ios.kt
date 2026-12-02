package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// No push on iOS (spec §3): nothing to turn on, and no permission prompt.
@Composable
internal actual fun rememberTurnOnNotifications(onResult: () -> Unit): () -> Unit = remember { {} }
