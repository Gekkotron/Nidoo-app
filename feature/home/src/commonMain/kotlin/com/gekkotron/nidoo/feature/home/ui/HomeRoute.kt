package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.feature.home.presentation.CardUi
import com.gekkotron.nidoo.feature.home.presentation.DashboardEvent
import com.gekkotron.nidoo.feature.home.presentation.DashboardViewModel
import com.gekkotron.nidoo.feature.home.presentation.HomeEvent
import com.gekkotron.nidoo.feature.home.presentation.HomeViewModel
import com.gekkotron.nidoo.transport.Route
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HomeRoute(
    onOpenSettings: () -> Unit = {},
    /** The link sheet's "Connection settings": straight to the Connection page. */
    onOpenConnectionSettings: () -> Unit = onOpenSettings,
    route: Route? = null,
    onRouteChange: (Route) -> Unit = {},
    windowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    onOpenHistory: ((String) -> Unit)? = null,
    onOpenEnergy: () -> Unit = {},
    onOpenVoice: (() -> Unit)? = null,
    viewModel: HomeViewModel = koinViewModel(),
    dashboardViewModel: DashboardViewModel = koinViewModel(),
) {
    // Always collected, whichever view is shown: the commands look cards up in this state first.
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dashboard by dashboardViewModel.state.collectAsStateWithLifecycle()
    fun cardOf(id: String): CardUi? = state.card(id) ?: dashboard.card(id)
    val voiceEnabled by viewModel.voiceEnabled.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var ask by rememberSaveable { mutableStateOf<HomeEvent.AskBeforeAction?>(null) }
    val unassigned = stringResource(Res.string.area_unassigned)
    HomeEventsEffect(
        viewModel.events, snackbar,
        onRetry = { id, c -> viewModel.send(id, c, cardOf(id)) },
        onRetryGroup = { g, c, ids -> viewModel.sendGroup(g, c, ids, cardOf(g)) },
        onAsk = { ask = it },
        onRetryRoom = viewModel::retryRoom,
        roomName = { area -> state.roomCards.firstOrNull { it.areaId == area }?.name ?: unassigned },
    )
    val flowRefused = stringResource(Res.string.widget_flow_refused)
    val flowFailed = stringResource(Res.string.widget_flow_failed)
    LaunchedEffect(dashboardViewModel, snackbar) {
        dashboardViewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.FlowRunFailed -> snackbar.showSnackbar(if (event.refused) flowRefused else flowFailed)
            }
        }
    }
    val askRow = ask?.let { event -> cardOf(event.id) }
    // The entity may have left Home while the dialog was queued (removed, hidden, kind changed): close silently.
    if (ask != null && askRow == null) LaunchedEffect(ask) { ask = null }
    val currentAsk = ask
    if (currentAsk != null && askRow != null) {
        val open = currentAsk.label == Res.string.card_confirm_open
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(stringResource(currentAsk.label, askRow.name)) },
            confirmButton = {
                TextButton(onClick = {
                    val id = currentAsk.id
                    val cmd = currentAsk.command
                    ask = null
                    viewModel.send(id, cmd, askRow)
                }) {
                    Text(stringResource(if (open) Res.string.card_action_open else Res.string.card_action_ring))
                }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(Res.string.card_cancel)) } },
        )
    }
    HomeScreen(
        state, viewModel::select, viewModel::tap, { id, c -> viewModel.send(id, c, cardOf(id)) }, snackbar,
        onCustomize = viewModel::customize,
        onOpenSettings = onOpenSettings,
        onOpenConnectionSettings = onOpenConnectionSettings,
        route = route,
        onRouteChange = onRouteChange,
        windowInsets = windowInsets,
        onSearch = viewModel::search,
        onOpenHistory = onOpenHistory,
        onSendGroup = { id, c -> viewModel.sendGroup(id, c, group = cardOf(id)) },
        onSendRoom = viewModel::sendRoom,
        onCustomizeGroup = { id, name, favorite -> viewModel.customizeGroup(id, name, favorite, cardOf(id)) },
        voiceEnabled = voiceEnabled,
        onOpenVoice = onOpenVoice,
        dashboard = dashboard,
        onSelectDashboard = dashboardViewModel::select,
        onRunFlow = dashboardViewModel::runFlow,
        onOpenEnergy = onOpenEnergy,
        onStartBoost = viewModel::startBoost,
        onCancelBoost = viewModel::cancelBoost,
        onDismissClimatError = viewModel::dismissClimatError,
        climatResults = viewModel.climatResults,
        loadTrend = viewModel::trend,
    )
}
