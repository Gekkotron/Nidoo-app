package com.gekkotron.nidoo.feature.automations.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.currentFormatLocale
import com.gekkotron.nidoo.designsystem.is24HourClock
import com.gekkotron.nidoo.designsystem.components.NidooCard
import com.gekkotron.nidoo.feature.automations.presentation.AlarmEditor
import com.gekkotron.nidoo.feature.automations.presentation.AlarmRow
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsUiState
import com.gekkotron.nidoo.feature.automations.presentation.weekdayText
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.wake_up_empty_body
import com.gekkotron.nidoo.feature.automations.resources.wake_up_empty_title
import com.gekkotron.nidoo.feature.automations.resources.wake_up_every_day
import com.gekkotron.nidoo.feature.automations.resources.wake_up_name
import com.gekkotron.nidoo.feature.automations.resources.wake_up_name_required
import com.gekkotron.nidoo.feature.automations.resources.wake_up_name_too_long
import com.gekkotron.nidoo.feature.automations.resources.wake_up_pick_a_day
import com.gekkotron.nidoo.feature.automations.resources.wake_up_save
import com.gekkotron.nidoo.feature.automations.resources.wake_up_unreadable
import com.gekkotron.nidoo.flows.FLOW_NAME_MAX_LENGTH
import com.gekkotron.nidoo.flows.WakeUpTime
import com.gekkotron.nidoo.flows.isFlowNameTooLong
import com.gekkotron.nidoo.format.firstDayOfWeek
import com.gekkotron.nidoo.format.shortWeekdayName
import org.jetbrains.compose.resources.stringResource

private const val DAYS_IN_WEEK = 7

@Composable
internal fun WakeUpSection(
    state: AutomationsUiState,
    onToggle: (String, Boolean) -> Unit,
    onAlarmTapped: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    when {
        state.isLoading && state.alarms.isEmpty() -> LazyColumn(
            modifier = modifier,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
        ) { items(PLACEHOLDER_ROWS) { PlaceholderRow() } }
        // Offline with nothing cached means "not heard from the hub yet", not "no alarms".
        state.alarms.isEmpty() -> if (!state.isOffline) EmptyCopy(Res.string.wake_up_empty_title, Res.string.wake_up_empty_body, modifier)
        else -> LazyColumn(
            modifier = modifier,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(NidooDimens.gridGap),
        ) {
            items(state.alarms, key = { it.id }) { row -> AlarmTile(row, state.isOffline, onToggle, onAlarmTapped) }
        }
    }
}

@Composable
private fun AlarmTile(row: AlarmRow, offline: Boolean, onToggle: (String, Boolean) -> Unit, onTapped: (String) -> Unit) {
    val locale = currentFormatLocale()
    val first = remember(locale) { firstDayOfWeek(locale) }
    val names = remember(locale) { (0 until DAYS_IN_WEEK).map { shortWeekdayName(it, locale) } }
    val summary = row.time?.let { alarmSummary(it, first, names) } ?: stringResource(Res.string.wake_up_unreadable)
    NidooCard(Modifier.fillMaxWidth(), minHeight = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .testTag("alarm_row_${row.id}")
                    .clickable(enabled = row.time != null && !offline) { onTapped(row.id) },
            ) {
                Text(row.name, style = NidooTheme.type.cardName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(summary, style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Switch(
                checked = row.enabled,
                onCheckedChange = { onToggle(row.id, it) },
                enabled = row.toggleEnabled,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .testTag("alarm_switch_${row.id}")
                    .semantics { contentDescription = row.name },
            )
        }
    }
}

@Composable
private fun alarmSummary(time: WakeUpTime, first: Int, names: List<String>): String {
    val clock = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
    val days = if (time.days.size == DAYS_IN_WEEK) {
        stringResource(Res.string.wake_up_every_day)
    } else {
        weekdayText(time.days, first) { names[it] }
    }
    return "$clock · $days"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AlarmEditorSheet(
    editor: AlarmEditor,
    onTime: (Int, Int) -> Unit,
    onDayToggled: (Int) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onName: (String) -> Unit,
) {
    val locale = currentFormatLocale()
    val is24Hour = is24HourClock()
    val picker = rememberTimePickerState(
        initialHour = editor.hour,
        initialMinute = editor.minute,
        is24Hour = is24Hour,
    )
    LaunchedEffect(picker.hour, picker.minute) { onTime(picker.hour, picker.minute) }
    val first = remember(locale) { firstDayOfWeek(locale) }
    val names = remember(locale) { (0 until DAYS_IN_WEEK).map { shortWeekdayName(it, locale) } }
    // Days run from the locale's first day; 0 = Sunday .. 6 = Saturday, the hub's numbering.
    val days = (0 until DAYS_IN_WEEK).map { (first + it) % DAYS_IN_WEEK }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .testTag("alarm_editor")
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The field owns its text: editor.name comes back through the VM's async combine,
            // and feeding that lagging value into the field drops keystrokes and moves the cursor.
            var name by rememberSaveable(editor.id) { mutableStateOf(editor.name) }
            val nameProblem = when {
                name.isBlank() -> stringResource(Res.string.wake_up_name_required)
                isFlowNameTooLong(name) -> stringResource(Res.string.wake_up_name_too_long, FLOW_NAME_MAX_LENGTH)
                else -> null
            }
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    onName(it)
                },
                label = { Text(stringResource(Res.string.wake_up_name)) },
                supportingText = nameProblem?.let { { Text(it) } },
                isError = nameProblem != null,
                enabled = !editor.saving,
                singleLine = true,
                textStyle = NidooTheme.type.cardName,
                modifier = Modifier.fillMaxWidth().testTag("alarm_name"),
            )
            Spacer(Modifier.height(16.dp))
            TimePicker(picker)
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                days.forEach { idx ->
                    FilterChip(
                        selected = idx in editor.days,
                        onClick = { onDayToggled(idx) },
                        enabled = !editor.saving,
                        label = { Text(names[idx]) },
                        modifier = Modifier.testTag("alarm_day_$idx"),
                    )
                }
            }
            if (editor.days.isEmpty()) {
                Text(stringResource(Res.string.wake_up_pick_a_day), style = NidooTheme.type.label, color = MaterialTheme.colorScheme.error)
            }
            editor.error?.let {
                Text(stringResource(it), style = NidooTheme.type.label, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onSave, enabled = editor.canSave, modifier = Modifier.fillMaxWidth().testTag("alarm_save")) {
                if (editor.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(Res.string.wake_up_save))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
