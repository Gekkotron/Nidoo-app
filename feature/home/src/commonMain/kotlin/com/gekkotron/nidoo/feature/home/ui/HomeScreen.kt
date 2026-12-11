package com.gekkotron.nidoo.feature.home.ui

import com.gekkotron.nidoo.feature.home.presentation.ClimatResult
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.components.LinkSheet
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.dashboards.HOUSE_DASHBOARD_ID
import com.gekkotron.nidoo.feature.home.presentation.CardUi
import com.gekkotron.nidoo.feature.home.presentation.DashboardScreenState
import com.gekkotron.nidoo.feature.home.presentation.DashboardView
import com.gekkotron.nidoo.feature.home.presentation.HomeUiState
import com.gekkotron.nidoo.feature.home.presentation.RoomFilter
import com.gekkotron.nidoo.feature.home.presentation.RoomKind
import com.gekkotron.nidoo.feature.home.presentation.TapAction
import com.gekkotron.nidoo.history.HistoryTrend
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.transport.Route
import com.gekkotron.nidoo.format.localHour
import kotlin.time.Clock

@OptIn(ExperimentalComposeUiApi::class) // the common BackHandler (Android back, iOS edge swipe)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onSelect: (RoomFilter) -> Unit,
    onTap: (CardUi) -> Unit,
    onSend: (String, Command) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    hour: Int = localHour(Clock.System.now().epochSeconds),
    windowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    onCustomize: (String, List<Area>, UiOverride) -> Unit = { _, _, _ -> },
    onOpenSettings: () -> Unit = {},
    onOpenConnectionSettings: () -> Unit = onOpenSettings,
    route: Route? = null,
    onRouteChange: (Route) -> Unit = {},
    onSearch: (String) -> Unit = {},
    onOpenHistory: ((String) -> Unit)? = null,
    /** A sheet's last 24 hours (its mini curve); null draws none. */
    loadTrend: (suspend (String) -> HistoryTrend?)? = null,
    onSendGroup: (String, Command) -> Unit = { _, _ -> },
    onSendRoom: (areaId: String, kind: RoomKind) -> Unit = { _, _ -> },
    onCustomizeGroup: (String, String, Boolean) -> Unit = { _, _, _ -> },
    voiceEnabled: Boolean = false,
    onOpenVoice: (() -> Unit)? = null,
    dashboard: DashboardScreenState = DashboardScreenState(),
    onSelectDashboard: (String) -> Unit = {},
    onRunFlow: (String) -> Unit = {},
    onOpenEnergy: () -> Unit = {},
    onStartBoost: (zone: String, setpoint: Double, minutes: Int) -> Unit = { _, _, _ -> },
    onCancelBoost: (zone: String) -> Unit = {},
    onDismissClimatError: () -> Unit = {},
    climatResults: Flow<ClimatResult> = emptyFlow(),
) {
    val layoutDirection = LocalLayoutDirection.current
    // Rooms design §6.5: the search field is always there on Rooms, in a room and on All devices.
    // Elsewhere (Favourites, Hidden, a dashboard) the header keeps its magnifier, which opens it.
    val dashboardSelected = dashboard.switcherVisible && dashboard.view !is DashboardView.House
    val fieldAlways = !dashboardSelected &&
        (state.selected == RoomFilter.Rooms || state.selected == RoomFilter.All || state.selected is RoomFilter.Area)
    var searchOpen by rememberSaveable { mutableStateOf(state.query.isNotBlank()) }
    // The screen owns the text: state.query comes back off Main, a frame or more late, and feeding it
    // back as the value would reset the field (and the IME) to the stale text on every keystroke.
    var searchText by rememberSaveable { mutableStateOf(state.query) }
    var fieldFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val searching = searchText.isNotBlank() || state.query.isNotBlank() || (searchOpen && !fieldAlways)
    val closeSearch = {
        focusManager.clearFocus()
        searchOpen = false
        searchText = ""
        onSearch("")
    }
    // Switching view ends a search (the view model clears the query with it): empty the field too.
    var lastSelected by rememberSaveable { mutableStateOf(state.selected.key) }
    LaunchedEffect(state.selected.key) {
        if (lastSelected != state.selected.key) {
            lastSelected = state.selected.key
            searchOpen = false
            searchText = ""
        }
    }
    // Back from a room goes to Rooms. Declared before the search handler: the last enabled one wins, so search closes first.
    val roomInView = (state.selected as? RoomFilter.Area)
        ?.takeIf { !dashboardSelected }
        ?.let { area -> state.roomCards.firstOrNull { it.areaId == area.id } }
    BackHandler(enabled = roomInView != null) { onSelect(RoomFilter.Rooms) }
    BackHandler(enabled = fieldFocused && !searching) { focusManager.clearFocus() }
    BackHandler(enabled = searching, onBack = closeSearch)
    var sheetId by rememberSaveable { mutableStateOf<String?>(null) }
    var customizeId by rememberSaveable { mutableStateOf<String?>(null) }
    var linkSheet by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var boostSheet by rememberSaveable { mutableStateOf(false) }
    // The boost sheet closes once the hub took what it sent; a refused command from the banner (sheet
    // closed) is a snackbar. One-shot results, collected under a stable key, so neither is lost.
    val climatError = stringResource(Res.string.climat_error)
    val dismissClimatError by rememberUpdatedState(onDismissClimatError)
    LaunchedEffect(climatResults, snackbarHostState) {
        climatResults.collect { result ->
            when (result) {
                ClimatResult.CONFIRMED -> boostSheet = false
                ClimatResult.REFUSED -> if (!boostSheet) {
                    launch {
                        dismissClimatError()
                        snackbarHostState.showSnackbar(climatError)
                    }
                }
            }
        }
    }
    // Searching always looks through House, even from a dashboard.
    val onDashboard = dashboardSelected && !searching
    val shownDashboard = (dashboard.view as? DashboardView.Shown)?.ui
    val showDashboardHeader = !onDashboard || shownDashboard?.showHeader == true
    val cardClick: (CardUi) -> Unit = { card ->
        when (card.tap) {
            TapAction.OPEN_SHEET -> sheetId = card.id
            TapAction.OPEN_HISTORY -> onOpenHistory?.invoke(card.id)
            else -> onTap(card)
        }
    }
    val cardLongClick: (CardUi) -> Unit = { card ->
        // Room groups spec §3: a light group's long-press opens its sheet (one switch per light);
        // a shutter group's opens Customize. Either sheet reaches the other.
        val customizes = if (card.isGroup) card.kind == Kind.COVER else !card.hasSheet
        if (customizes) customizeId = card.id else sheetId = card.id
    }
    val cardForce: (CardUi) -> Unit = { card ->
        val next = if (card.forceToggle == true) "eco" else "performance"
        onSend(card.id, Command.SetHvacMode(next))
    }
    // Without a history screen (iOS), a sensor card has no tap: it must not look pressable.
    CompositionLocalProvider(LocalHistoryOpens provides (onOpenHistory != null)) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = NidooTheme.colors.content,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = windowInsets,
        ) { padding ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = when {
                    maxWidth < 600.dp -> 2
                    maxWidth < 840.dp -> 3
                    else -> 4
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.testTag("home-grid"),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(layoutDirection) + 16.dp,
                        end = padding.calculateEndPadding(layoutDirection) + 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
                    verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
                ) {
                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) { HomeHeader(state, hour, dashboard = dashboard, showGreeting = showDashboardHeader, room = roomInView.takeIf { !searching }, onSwitcherClick = { picker = true }, onPillClick = { linkSheet = true }, onHeroLongClick = { state.hero?.let { customizeId = it.id } }, showSearch = !fieldAlways, onSearchClick = { searchOpen = true }, onSettingsClick = onOpenSettings, voiceEnabled = voiceEnabled, onVoiceClick = onOpenVoice) }
                    if (searching || fieldAlways) {
                        val opened = searchOpen && !fieldAlways
                        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                            HomeSearchField(
                                text = searchText,
                                onTextChange = { searchText = it; onSearch(it) },
                                onClear = closeSearch,
                                showClear = searchText.isNotEmpty() || opened,
                                autoFocus = opened,
                                onFocusChange = { fieldFocused = it },
                            )
                        }
                    }
                    // Results replace the pills while searching.
                    if (!searching && showDashboardHeader) {
                        item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                            // On a dashboard a pill goes back to House, on that view.
                            HomeChips(state, inRoom = roomInView != null, onSelect = { if (onDashboard) onSelectDashboard(HOUSE_DASHBOARD_ID); onSelect(it) })
                        }
                    }
                    val climat = state.climat
                    if (climat != null && !onDashboard && !searching) {
                        item(key = "climat-banner", span = { GridItemSpan(maxLineSpan) }) {
                            ClimatBanner(climat, onBoost = { boostSheet = true }, onCancel = { onCancelBoost(climat.zone) })
                        }
                    }
                    if (onDashboard) {
                        when (val view = dashboard.view) {
                            is DashboardView.Loading -> item(key = "dashboard-loading", span = { GridItemSpan(maxLineSpan) }) {
                                Text(stringResource(Res.string.dashboard_loading), style = NidooTheme.type.body, modifier = Modifier.padding(vertical = 24.dp))
                            }
                            is DashboardView.Shown -> if (view.ui.tiles.isEmpty()) {
                                item(key = "dashboard-empty", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(stringResource(Res.string.dashboard_empty), style = NidooTheme.type.body, modifier = Modifier.padding(vertical = 24.dp))
                                }
                            } else {
                                dashboardTiles(
                                    view.ui.tiles, dashboard.runningFlows,
                                    onEntityClick = cardClick, onEntityLongClick = cardLongClick,
                                    onSendGroup = onSendGroup, onForce = cardForce, onSend = onSend,
                                    onRunFlow = onRunFlow, onOpenEnergy = onOpenEnergy, onOpenHistory = onOpenHistory,
                                )
                            }
                            DashboardView.House -> Unit
                        }
                    }
                    if (!onDashboard && !searching && state.selected == RoomFilter.Rooms) {
                        // Two columns per card where they pair up; on an odd grid (3 columns) a 2-span card would leave a column empty on every row.
                        items(state.roomCards, key = { "room-" + it.areaId }, span = { GridItemSpan(if (maxLineSpan % 2 == 0) 2 else maxLineSpan) }) { room ->
                            RoomCard(
                                room,
                                onOpen = { onSelect(RoomFilter.Area(room.areaId)) },
                                onLights = { onSendRoom(room.areaId, RoomKind.LIGHT) },
                                onShutters = { onSendRoom(room.areaId, RoomKind.COVER) },
                            )
                        }
                    }
                    if (searching && state.query.isNotBlank() && state.cards.isEmpty()) {
                        item(key = "no-match", span = { GridItemSpan(maxLineSpan) }) {
                            Text(stringResource(Res.string.search_no_match, state.query.trim()), style = NidooTheme.type.body, modifier = Modifier.padding(vertical = 24.dp))
                        }
                    }
                    if (state.loading && !onDashboard) {
                        item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                            Text(stringResource(Res.string.home_discovering), style = NidooTheme.type.body, modifier = Modifier.padding(vertical = 24.dp))
                        }
                    }
                    if (!onDashboard) {
                        if (state.sections.isEmpty() && state.strip.isEmpty()) {
                            // Favourites, Hidden and search results: one flat grid.
                            homeCards(state.cards, cardClick, cardLongClick, cardForce, onSend, onSendGroup)
                        } else {
                            // A room or All devices (rooms design §6.4): sensors as pills, then one block per type.
                            if (state.strip.isNotEmpty()) {
                                item(key = "strip", span = { GridItemSpan(maxLineSpan) }) {
                                    SensorStrip(state.strip, onClick = cardClick, onLongClick = cardLongClick)
                                }
                            }
                            state.sections.forEach { section ->
                                if (section.showLabel) {
                                    item(key = "section-" + section.section.name, span = { GridItemSpan(maxLineSpan) }) { SectionLabel(section.section) }
                                }
                                homeCards(section.cards, cardClick, cardLongClick, cardForce, onSend, onSendGroup)
                            }
                        }
                    }
                }
                // Edge-to-edge: keep scrolled cards from colliding with the clock and status icons.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(padding.calculateTopPadding())
                        .background(NidooTheme.colors.backgroundTop.copy(alpha = 0.92f))
                        .testTag("status-scrim"),
                )
            }
        }
    }
    val climatUi = state.climat
    if (boostSheet && climatUi != null) {
        BoostSheet(
            climatUi,
            sending = state.climatSending,
            error = state.climatError,
            onStart = { target, minutes -> onStartBoost(climatUi.zone, target, minutes) },
            onCancel = { onCancelBoost(climatUi.zone) },
            onDismiss = { boostSheet = false; onDismissClimatError() },
        )
    }
    val sheetCard = sheetId?.let { state.card(it) ?: dashboard.card(it) }
    if (sheetCard != null) {
        // Keyed: a dismissed sheet's state stays hidden, so the group sheet a member returns to needs a fresh one.
        key(sheetCard.id) {
            ControlSheet(
                sheetCard,
                onSend = onSend,
                onCustomize = { sheetId = null; customizeId = sheetCard.id },
                onDismiss = { sheetId = null },
                onOpenHistory = onOpenHistory?.let { open -> { sheetId = null; open(sheetCard.id) } },
                onSendGroup = onSendGroup,
                onCustomizeMember = { member -> sheetId = null; customizeId = member },
                loadTrend = loadTrend,
            )
        }
    }
    val customizeCard = customizeId?.let { state.card(it) ?: dashboard.card(it) }
    if (customizeCard != null) {
        if (customizeCard.isGroup) {
            GroupCustomizeSheet(
                customizeCard,
                onSave = { name, favorite -> onCustomizeGroup(customizeCard.id, name, favorite) },
                onDismiss = { customizeId = null },
            )
        } else {
            CustomizeSheet(
                customizeCard,
                state.rooms,
                onSave = { newRooms, override -> onCustomize(customizeCard.id, newRooms, override) },
                onDismiss = { customizeId = null },
            )
        }
    }
    if (picker) {
        DashboardPickerSheet(
            dashboard.entries, dashboard.selectedId,
            onPick = { picker = false; onSelectDashboard(it) },
            onDismiss = { picker = false },
        )
    }
    if (linkSheet) {
        LinkSheet(
            state.link,
            route = route,
            onRouteChange = onRouteChange,
            onOpenSettings = { linkSheet = false; onOpenConnectionSettings() },
            onDismiss = { linkSheet = false },
        )
    }
}
