package com.gekkotron.nidoo.feature.automations.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.animationsEnabled
import com.gekkotron.nidoo.designsystem.components.ChipItem
import com.gekkotron.nidoo.designsystem.components.NidooCard
import com.gekkotron.nidoo.designsystem.components.RoomChips
import com.gekkotron.nidoo.feature.automations.presentation.AreaLabel
import com.gekkotron.nidoo.feature.automations.presentation.AutomationChip
import com.gekkotron.nidoo.feature.automations.presentation.AutomationRow
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsUiState
import com.gekkotron.nidoo.feature.automations.presentation.RoutineSection
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.automations_chip_all
import com.gekkotron.nidoo.feature.automations.resources.automations_chip_unassigned
import com.gekkotron.nidoo.feature.automations.resources.automations_empty_body
import com.gekkotron.nidoo.feature.automations.resources.automations_empty_title
import com.gekkotron.nidoo.feature.automations.resources.automations_loading
import com.gekkotron.nidoo.feature.automations.resources.automations_offline_banner
import com.gekkotron.nidoo.feature.automations.resources.automations_title
import com.gekkotron.nidoo.feature.automations.resources.labels_edit_action
import com.gekkotron.nidoo.feature.automations.resources.rooms_move_action
import com.gekkotron.nidoo.feature.automations.resources.routines_section_flows
import com.gekkotron.nidoo.feature.automations.resources.routines_section_wake_up
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.rememberResourceEnvironment
import org.jetbrains.compose.resources.stringResource

internal const val PLACEHOLDER_ROWS = 4

@Composable
fun AutomationsScreen(
    state: AutomationsUiState,
    onChipSelected: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onToastShown: () -> Unit,
    onSectionSelected: (RoutineSection) -> Unit,
    onAlarmTapped: (String) -> Unit,
    onEditorTime: (Int, Int) -> Unit,
    onEditorDayToggled: (Int) -> Unit,
    onEditorDismissed: () -> Unit,
    onEditorSave: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    onLabelSelected: (String?) -> Unit = {},
    onLabelPicked: (String) -> Unit = {},
    onLabelTurnedAll: (String, Boolean) -> Unit = { _, _ -> },
    onEditLabels: (String) -> Unit = {},
    onEditorName: (String) -> Unit = {},
    onLabelEditorToggled: (String) -> Unit = {},
    onLabelEditorDismissed: () -> Unit = {},
    onLabelEditorSave: () -> Unit = {},
    onRoomMenu: (String) -> Unit = {},
    onRoomPicked: (String?) -> Unit = {},
    onRoomMenuDismissed: () -> Unit = {},
    onRoomMenuEditLabels: () -> Unit = {},
) {
    val layoutDirection = LocalLayoutDirection.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val environment = rememberResourceEnvironment()
    // One-shot: acknowledged right away, and shown from the screen's scope so the toast clearing does not cancel it.
    LaunchedEffect(state.toast) {
        state.toast?.let { message ->
            scope.launch { snackbar.showSnackbar(routinesMessageText(environment, message)) }
            onToastShown()
        }
    }
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = NidooTheme.colors.content,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = windowInsets,
    ) { padding ->
        val start = padding.calculateStartPadding(layoutDirection) + 16.dp
        val end = padding.calculateEndPadding(layoutDirection) + 16.dp
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding() + 8.dp)) {
            Text(
                stringResource(Res.string.automations_title),
                style = NidooTheme.type.display,
                modifier = Modifier.padding(start = start, end = end, top = 8.dp).semantics { heading() },
            )
            if (state.isOffline) {
                Text(
                    stringResource(Res.string.automations_offline_banner),
                    style = NidooTheme.type.label,
                    color = NidooTheme.colors.contentMuted,
                    modifier = Modifier.padding(start = start, end = end, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Spacer(Modifier.height(8.dp))
            SectionSwitch(state.section, onSectionSelected, Modifier.padding(start = start, end = end))
            Spacer(Modifier.height(8.dp))
            if (state.section == RoutineSection.Flows) {
                AutomationChips(state, onChipSelected, Modifier.padding(horizontal = 16.dp))
                LabelFilterChips(state, onLabelSelected, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
                state.labelSwitch?.let { switch ->
                    LabelSwitchCard(switch, onLabelPicked, onLabelTurnedAll, Modifier.padding(start = start, end = end, top = 12.dp))
                }
            }
            val loadingLabel = stringResource(Res.string.automations_loading)
            val listPadding = PaddingValues(start = start, end = end, top = 12.dp, bottom = padding.calculateBottomPadding() + 24.dp)
            when {
                state.section == RoutineSection.WakeUp -> WakeUpSection(
                    state = state,
                    onToggle = onToggle,
                    onAlarmTapped = onAlarmTapped,
                    contentPadding = listPadding,
                    modifier = Modifier.fillMaxSize(),
                )
                state.isLoading && state.rows.isEmpty() -> LazyColumn(
                    modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = loadingLabel },
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
                ) { items(PLACEHOLDER_ROWS) { PlaceholderRow() } }
                // Offline with nothing cached means "not heard from the hub yet", not "no automations".
                state.rows.isEmpty() -> if (!state.isOffline) EmptyState(Modifier.fillMaxSize())
                else -> LazyColumn(
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
                ) { items(state.rows, key = { it.id }) { row -> AutomationTile(row, onToggle, onRoomMenu, onEditLabels) } }
            }
            state.editor?.let { editor ->
                AlarmEditorSheet(editor, onEditorTime, onEditorDayToggled, onEditorDismissed, onEditorSave, onEditorName)
            }
            state.labelEditor?.let { editor ->
                LabelEditorSheet(editor, onLabelEditorToggled, onLabelEditorDismissed, onLabelEditorSave)
            }
            state.roomMenu?.let { menu ->
                RoomMenuSheet(menu, onRoomPicked, onRoomMenuDismissed, onRoomMenuEditLabels)
            }
        }
    }
}

@Composable
private fun SectionSwitch(selected: RoutineSection, onSelect: (RoutineSection) -> Unit, modifier: Modifier) {
    val sections = listOf(
        Triple(RoutineSection.Flows, Res.string.routines_section_flows, "routines_section_flows"),
        Triple(RoutineSection.WakeUp, Res.string.routines_section_wake_up, "routines_section_wake_up"),
    )
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        sections.forEachIndexed { index, (section, label, tag) ->
            SegmentedButton(
                selected = selected == section,
                onClick = { onSelect(section) },
                shape = SegmentedButtonDefaults.itemShape(index, sections.size),
                modifier = Modifier.testTag(tag),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun AutomationChips(state: AutomationsUiState, onSelect: (String) -> Unit, modifier: Modifier) {
    val all = stringResource(Res.string.automations_chip_all)
    val unassigned = stringResource(Res.string.automations_chip_unassigned)
    val items = state.chips.map { chip ->
        ChipItem(
            chip.key,
            when (chip) {
                AutomationChip.All -> all
                is AutomationChip.Room -> chip.name
                AutomationChip.Unassigned -> unassigned
            },
        )
    }
    RoomChips(items, state.selectedChipKey, onSelect, modifier)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AutomationTile(
    row: AutomationRow,
    onToggle: (String, Boolean) -> Unit,
    onRoomMenu: (String) -> Unit,
    onEditLabels: (String) -> Unit,
) {
    val area = when (val label = row.area) {
        is AreaLabel.Named -> label.name
        AreaLabel.Unassigned -> stringResource(Res.string.automations_chip_unassigned)
        null -> null
    }
    val editLabels = stringResource(Res.string.labels_edit_action)
    val move = stringResource(Res.string.rooms_move_action)
    // The whole tile is the switch, so TalkBack reads "<name>, <area>, switch, on/off" and the tile is the touch target.
    // A long press (or the "Move to a room" accessibility action) opens the flow's room menu; "Edit labels" goes
    // straight to its labels.
    NidooCard(
        Modifier.fillMaxWidth()
            .combinedClickable(
                enabled = row.toggleEnabled,
                role = Role.Switch,
                onLongClick = if (row.canMove) ({ onRoomMenu(row.id) }) else null,
                onClick = { onToggle(row.id, !row.enabled) },
            )
            .semantics {
                toggleableState = ToggleableState(row.enabled)
                val actions = buildList {
                    if (row.canMove) add(CustomAccessibilityAction(move) { onRoomMenu(row.id); true })
                    if (row.canEditLabels) add(CustomAccessibilityAction(editLabels) { onEditLabels(row.id); true })
                }
                if (actions.isNotEmpty()) customActions = actions
            }
            .testTag("automation_row_${row.id}"),
        minHeight = 0.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(row.name, style = NidooTheme.type.cardName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (area != null) {
                    Text(area, style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (row.labels.isNotEmpty()) LabelPills(row.labels)
            }
            Switch(
                checked = row.enabled,
                onCheckedChange = null,
                enabled = row.toggleEnabled,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** Tile-shaped muted block with a gentle pulse (still with animations off); stands in for a row until the first snapshot lands. */
@Composable
internal fun PlaceholderRow() {
    val pulse = if (animationsEnabled()) {
        rememberInfiniteTransition(label = "automations-placeholder").animateFloat(
            initialValue = 0.35f,
            targetValue = 0.7f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "alpha",
        )
    } else {
        null
    }
    // Read in the layer block, so each frame only re-runs the draw phase.
    NidooCard(Modifier.fillMaxWidth().testTag("automations-placeholder").graphicsLayer { alpha = pulse?.value ?: PLACEHOLDER_STILL_ALPHA }, minHeight = 0.dp) {
        Box(Modifier.height(36.dp))
    }
}

@Composable
private fun EmptyState(modifier: Modifier) = EmptyCopy(Res.string.automations_empty_title, Res.string.automations_empty_body, modifier)

@Composable
internal fun EmptyCopy(title: StringResource, body: StringResource, modifier: Modifier) {
    Column(modifier.padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(title), style = NidooTheme.type.cardName, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(body),
            style = NidooTheme.type.body,
            color = NidooTheme.colors.contentMuted,
            textAlign = TextAlign.Center,
        )
    }
}

private const val PLACEHOLDER_STILL_ALPHA = 0.5f
