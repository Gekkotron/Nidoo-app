package com.gekkotron.nidoo.feature.security.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.charts.HistoryIconButton
import com.gekkotron.nidoo.designsystem.charts.HistoryTrendStrip
import com.gekkotron.nidoo.designsystem.charts.SparkSeries
import com.gekkotron.nidoo.history.HistoryTrend
import com.gekkotron.nidoo.feature.security.resources.*
import com.gekkotron.nidoo.feature.security.presentation.SensorRow
import com.gekkotron.nidoo.feature.security.presentation.Since
import kotlin.time.Instant

/** Name, room and state, the one setting Security owns (whether the sensor is listed here, security spec §4.4), and a way to Home's customise sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SensorSheet(
    row: SensorRow,
    now: Instant,
    onHide: () -> Unit,
    onDismiss: () -> Unit,
    onCustomize: (() -> Unit)? = null,
    onOpenHistory: (() -> Unit)? = null,
    /** The sensor's last 24 hours for the mini curve under the title; null draws none. */
    loadTrend: (suspend (String) -> HistoryTrend?)? = null,
) {
    val openHistory = onOpenHistory?.let { open -> { open(); onDismiss() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // History sits beside the title, in view without scrolling.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.name, style = NidooTheme.type.display.copy(fontSize = 22.sp), modifier = Modifier.weight(1f))
                if (openHistory != null) HistoryIconButton(openHistory, stringResource(Res.string.security_history))
            }
            Text(
                listOf(row.areaName ?: stringResource(Res.string.security_unassigned), stateWord(row)).joinToString(" · "),
                style = NidooTheme.type.body,
            )
            if (openHistory != null && loadTrend != null) {
                HistoryTrendStrip(
                    key = row.id,
                    load = { loadTrend(row.id)?.let { SparkSeries(it.values, it.step) } },
                    label = stringResource(Res.string.security_trend_24h),
                    contentDescription = stringResource(Res.string.security_trend_description, row.name),
                    onClick = openHistory,
                )
            }
            if (sinceSpan(row, now) != null) {
                val line = when (val since = row.since) {
                    is Since.At -> stringResource(
                        Res.string.security_since_at,
                        sinceDateText(since.at, now),
                    )
                    is Since.Over -> since.window.inWholeDays.toInt().let { pluralStringResource(Res.plurals.security_no_change, it, it) }
                    null -> null
                }
                if (line != null) Text(line, style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NidooDimens.minTouch)
                    .toggleable(value = true, role = Role.Switch, onValueChange = { if (!it) onHide() }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.security_show), Modifier.weight(1f))
                Switch(checked = true, onCheckedChange = null)
            }
            Text(stringResource(Res.string.security_hide_hint), style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted)
            if (onCustomize != null) CustomizeLink(onCustomize)
        }
    }
}
