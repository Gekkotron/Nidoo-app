package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.components.NidooCard
import com.gekkotron.nidoo.designsystem.rememberCurrentTime
import com.gekkotron.nidoo.feature.alerts.resources.*
import com.gekkotron.nidoo.feature.alerts.presentation.RecentAlertsViewModel
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.rememberResourceEnvironment
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** The Security tab's "Recent alerts" (push alerts spec §7.1). Stateless; [RecentAlertsRoute] feeds it. */
@Composable
fun RecentAlertsSection(
    alerts: List<Alert>,
    now: Instant,
    notificationsOff: Boolean,
    onTurnOn: () -> Unit,
    onOpen: (String) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.alerts_recent),
                style = NidooTheme.type.label,
                color = NidooTheme.colors.contentMuted,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = onSeeAll) { Text(stringResource(Res.string.alerts_see_all)) }
        }
        if (notificationsOff) NotificationsBanner(onTurnOn)
        if (alerts.isEmpty()) {
            Text(stringResource(Res.string.alerts_empty), style = NidooTheme.type.body, color = NidooTheme.colors.contentMuted)
        } else {
            alerts.forEach { alert -> AlertRow(alert, now, onClick = { onOpen(alert.id) }) }
        }
    }
}

@Composable
private fun NotificationsBanner(onTurnOn: () -> Unit) {
    NidooCard(Modifier.fillMaxWidth(), accent = true, minHeight = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.alerts_notifications_off), style = NidooTheme.type.label, modifier = Modifier.weight(1f))
            TextButton(onClick = onTurnOn) { Text(stringResource(Res.string.alerts_turn_on)) }
        }
    }
}

/**
 * The Security tab's always-composed effects, kept out of the lazy list so they run while the section is below the
 * fold: the permission is re-read on every resume, and the catch-up message is shown on [snackbar] once per sync
 * (acknowledged first, so a second sync while the snackbar is up shows its own message after it).
 */
@Composable
fun RecentAlertsEffects(snackbar: SnackbarHostState, viewModel: RecentAlertsViewModel = koinViewModel()) {
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPermission()
        onPauseOrDispose {}
    }
    val environment = rememberResourceEnvironment()
    LaunchedEffect(viewModel, snackbar, environment) {
        viewModel.catchUp.filter { it > 0 }.collect { count ->
            viewModel.acknowledgeCatchUp()
            snackbar.showSnackbar(getPluralString(environment, Res.plurals.alerts_catch_up, count, count))
        }
    }
}

/** Wires the section to Room and the notification permission; the effects live in [RecentAlertsEffects]. */
@Composable
fun RecentAlertsRoute(
    onOpenAll: () -> Unit,
    deviceSheet: DeviceSheet? = null,
    viewModel: RecentAlertsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val now by rememberCurrentTime()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val turnOn = rememberTurnOnNotifications(onResult = viewModel::refreshPermission)
    RecentAlertsSection(state.alerts, now, state.notificationsOff, onTurnOn = turnOn, onOpen = { openId = it }, onSeeAll = onOpenAll)
    openId?.let { id -> AlertDetailRoute(id, onDismiss = { openId = null }, deviceSheet = deviceSheet) }
}
