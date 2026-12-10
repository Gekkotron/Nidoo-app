package com.gekkotron.nidoo.feature.automations.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.components.ChipItem
import com.gekkotron.nidoo.designsystem.components.NidooCard
import com.gekkotron.nidoo.designsystem.components.RoomChips
import com.gekkotron.nidoo.feature.automations.presentation.ALL_KEY
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsUiState
import com.gekkotron.nidoo.feature.automations.presentation.LabelEditor
import com.gekkotron.nidoo.feature.automations.presentation.LabelSwitchUi
import com.gekkotron.nidoo.feature.automations.presentation.LabelUi
import com.gekkotron.nidoo.feature.automations.presentation.RoutinesMessage
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.label_reason_invalid
import com.gekkotron.nidoo.feature.automations.resources.label_skipped_flow
import com.gekkotron.nidoo.feature.automations.resources.label_switch_not_changed_many
import com.gekkotron.nidoo.feature.automations.resources.label_switch_not_changed_one
import com.gekkotron.nidoo.feature.automations.resources.label_switch_nothing
import com.gekkotron.nidoo.feature.automations.resources.label_switch_off_many
import com.gekkotron.nidoo.feature.automations.resources.label_switch_off_one
import com.gekkotron.nidoo.feature.automations.resources.label_switch_on_many
import com.gekkotron.nidoo.feature.automations.resources.label_switch_on_one
import com.gekkotron.nidoo.feature.automations.resources.label_switch_picked
import com.gekkotron.nidoo.feature.automations.resources.label_switch_sentence
import com.gekkotron.nidoo.feature.automations.resources.labels_filter_all
import com.gekkotron.nidoo.feature.automations.resources.labels_needs_two
import com.gekkotron.nidoo.feature.automations.resources.labels_save
import com.gekkotron.nidoo.feature.automations.resources.labels_title
import com.gekkotron.nidoo.feature.automations.resources.labels_turn_all_off
import com.gekkotron.nidoo.feature.automations.resources.labels_turn_all_on
import com.gekkotron.nidoo.flows.LabelAction
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** The web UI's label colours (`.label-chip--<color>`), for dark and light themes; an unknown name is slate. */
internal fun labelColor(name: String, dark: Boolean): Color {
    val (onDark, onLight) = when (name) {
        "blue" -> 0xFF7AA7FF to 0xFF2F5FB3
        "amber" -> 0xFFFFC457 to 0xFF8F6613
        "green" -> 0xFF6FF0BF to 0xFF2F6B4A
        "red" -> 0xFFFF7A7A to 0xFFB23A3A
        "purple" -> 0xFFA99BFF to 0xFF6A5ACD
        "teal" -> 0xFF58E1FF to 0xFF2D6F86
        "pink" -> 0xFFFF8FC0 to 0xFFA63D72
        else -> 0xFFA8B3C4 to 0xFF4F5B6B
    }
    return Color(if (dark) onDark else onLight)
}

@Composable
private fun LabelDot(color: String) {
    // requiredSize: a segmented button's icon slot would stretch it into a bar.
    Box(Modifier.requiredSize(8.dp).clip(CircleShape).background(labelColor(color, NidooTheme.colors.isDark)))
}

/** A flow's labels under its name: a coloured dot and the name of each. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabelPills(labels: List<LabelUi>, modifier: Modifier = Modifier) {
    FlowRow(modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEach { label ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("label_pill_${label.id}")) {
                LabelDot(label.color)
                Spacer(Modifier.width(4.dp))
                Text(label.name, style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The label filter: every label of the catalog after an "all labels" chip. Hidden when the hub has no labels. */
@Composable
internal fun LabelFilterChips(state: AutomationsUiState, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    if (state.labelChips.isEmpty()) return
    val all = stringResource(Res.string.labels_filter_all)
    val items = listOf(ChipItem(ALL_KEY, all)) + state.labelChips.map { ChipItem(it.id, it.name) }
    RoomChips(items, state.selectedLabel ?: ALL_KEY, { key -> onSelect(key.takeIf { it != ALL_KEY }) }, modifier.testTag("label_filter"))
}

/** The label switch: pick a choice's label, or turn a standalone label's flows on or off. */
@Composable
internal fun LabelSwitchCard(
    switch: LabelSwitchUi,
    onPick: (String) -> Unit,
    onTurnAll: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    NidooCard(modifier.fillMaxWidth().testTag("label_switch"), minHeight = 0.dp) {
        Column {
            when (switch) {
                is LabelSwitchUi.Choice -> {
                    Text(switch.name, style = NidooTheme.type.cardName, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(8.dp))
                    if (switch.canPick) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            switch.options.forEachIndexed { index, label ->
                                SegmentedButton(
                                    selected = label.id == switch.current,
                                    onClick = { onPick(label.id) },
                                    enabled = switch.enabled,
                                    shape = SegmentedButtonDefaults.itemShape(index, switch.options.size),
                                    modifier = Modifier.testTag("label_pick_${label.id}"),
                                    icon = { LabelDot(label.color) },
                                ) { Text(label.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    } else {
                        Text(stringResource(Res.string.labels_needs_two), style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted)
                    }
                }
                is LabelSwitchUi.Standalone -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LabelDot(switch.label.color)
                        Spacer(Modifier.width(6.dp))
                        Text(switch.label.name, style = NidooTheme.type.cardName, modifier = Modifier.semantics { heading() })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onTurnAll(switch.label.id, true) },
                            enabled = switch.enabled,
                            modifier = Modifier.weight(1f).testTag("label_all_on"),
                        ) { Text(stringResource(Res.string.labels_turn_all_on), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = { onTurnAll(switch.label.id, false) },
                            enabled = switch.enabled,
                            modifier = Modifier.weight(1f).testTag("label_all_off"),
                        ) { Text(stringResource(Res.string.labels_turn_all_off), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

/** Sets the labels a flow carries: one chip per catalog label, then Save. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LabelEditorSheet(editor: LabelEditor, onToggle: (String) -> Unit, onDismiss: () -> Unit, onSave: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .testTag("label_editor")
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Text(editor.flowName, style = NidooTheme.type.cardName, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(Res.string.labels_title), style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                editor.options.forEach { label ->
                    FilterChip(
                        selected = label.id in editor.selected,
                        onClick = { onToggle(label.id) },
                        enabled = !editor.saving,
                        leadingIcon = { LabelDot(label.color) },
                        label = { Text(label.name) },
                        modifier = Modifier.testTag("label_option_${label.id}"),
                    )
                }
            }
            editor.error?.let {
                Text(stringResource(it), style = NidooTheme.type.label, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onSave, enabled = !editor.saving, modifier = Modifier.fillMaxWidth().testTag("label_save")) {
                if (editor.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(Res.string.labels_save))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * The snackbar text of [message]. A switch reads like the web UI: "Summer picked: 2 on, 2 off. 1 not changed:
 * Old heater (invalid)." / « Été choisi : 2 activées, 2 désactivées. ». French counts take the plural for every
 * count but 1, as the web UI does (CLDR would make 0 singular).
 */
internal suspend fun routinesMessageText(environment: ResourceEnvironment, message: RoutinesMessage): String {
    suspend fun s(res: StringResource, vararg args: Any) = getString(environment, res, *args)
    suspend fun count(n: Int, one: StringResource, many: StringResource) = s(if (n == 1) one else many, n)
    return when (message) {
        is RoutinesMessage.Text -> s(message.res)
        is RoutinesMessage.LabelSwitched -> {
            val on = count(message.enabled, Res.string.label_switch_on_one, Res.string.label_switch_on_many)
            val off = count(message.disabled, Res.string.label_switch_off_one, Res.string.label_switch_off_many)
            val counts = when {
                message.enabled + message.disabled == 0 -> s(Res.string.label_switch_nothing)
                message.action == LabelAction.Pick -> "$on, $off"
                message.action == LabelAction.On -> on
                else -> off
            }
            val head = if (message.action == LabelAction.Pick) s(Res.string.label_switch_picked, message.label) else message.label
            buildString {
                append(s(Res.string.label_switch_sentence, head, counts))
                if (message.skipped.isNotEmpty()) {
                    val names = message.skipped.map { f ->
                        val reason = if (f.reason == "invalid") s(Res.string.label_reason_invalid) else f.reason
                        s(Res.string.label_skipped_flow, f.name, reason)
                    }
                    val lead = count(message.skipped.size, Res.string.label_switch_not_changed_one, Res.string.label_switch_not_changed_many)
                    append(' ').append(s(Res.string.label_switch_sentence, lead, names.joinToString(", ")))
                }
            }
        }
    }
}
