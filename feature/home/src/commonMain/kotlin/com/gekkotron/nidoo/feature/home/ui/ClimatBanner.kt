package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.currentFormatLocale
import com.gekkotron.nidoo.designsystem.components.NidooCard
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.feature.home.presentation.BoostDurations
import com.gekkotron.nidoo.feature.home.presentation.CardFormatter
import com.gekkotron.nidoo.feature.home.presentation.ClimatBannerUi
import com.gekkotron.nidoo.feature.home.presentation.ClimatWhy
import com.gekkotron.nidoo.feature.home.presentation.DurationLabel
import com.gekkotron.nidoo.feature.home.presentation.StepMath
import com.gekkotron.nidoo.format.FormatLocale
import com.gekkotron.nidoo.format.formatEpochSeconds
import com.gekkotron.nidoo.format.systemLocale
import kotlin.time.Clock

private const val BOOST_STEP = 0.5
private const val DEFAULT_BOOST_TARGET = 20.0

/** Unix seconds as the phone's local "HH:mm". */
private fun clock(unixSec: Long): String = formatEpochSeconds(unixSec, "HH:mm", systemLocale())

private fun degrees(value: Double?, locale: FormatLocale): String = (value?.let { CardFormatter.number(it, locale) } ?: "—") + "°"

@Composable
private fun whyText(why: ClimatWhy): String = stringResource(
    when (why) {
        ClimatWhy.SCHEDULE -> Res.string.climat_why_schedule
        ClimatWhy.BOOST -> Res.string.climat_why_boost
        ClimatWhy.HOLD -> Res.string.climat_why_hold
        ClimatWhy.ECO -> Res.string.climat_why_eco
        ClimatWhy.AWAY -> Res.string.climat_why_away
        ClimatWhy.HOLIDAY -> Res.string.climat_why_holiday
        ClimatWhy.EMPTY -> Res.string.climat_why_empty
        ClimatWhy.SAFETY -> Res.string.climat_why_safety
        ClimatWhy.IDLE -> Res.string.climat_why_idle
        ClimatWhy.OTHER -> Res.string.climat_why_other
    },
)

/** The room's Climat banner (mockup option A): room reading, Climat's target and why, with Boost or Cancel. */
@Composable
internal fun ClimatBanner(ui: ClimatBannerUi, onBoost: () -> Unit, onCancel: () -> Unit) {
    val locale = currentFormatLocale()
    NidooCard(
        modifier = Modifier.fillMaxWidth().testTag("climat-banner"),
        accent = ui.boost != null,
        onClick = if (ui.canBoost) onBoost else null,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.climat_title), style = NidooTheme.type.body)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(degrees(ui.reading, locale), style = NidooTheme.type.display.copy(fontSize = 36.sp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(Res.string.sheet_target), style = NidooTheme.type.body)
                    Text(degrees(ui.target, locale), style = NidooTheme.type.display.copy(fontSize = 22.sp))
                }
            }
            val status = when {
                ui.boost != null -> stringResource(Res.string.climat_boost_until, CardFormatter.number(ui.boost.target, locale), clock(ui.boost.until))
                ui.holdUntil != null -> stringResource(Res.string.climat_hold_until, clock(ui.holdUntil))
                // Safety says why it acts (spec §6.3); the schedule says which block it follows.
                ui.why in setOf(ClimatWhy.SCHEDULE, ClimatWhy.SAFETY) && ui.reason.isNotBlank() -> whyText(ui.why) + " · " + ui.reason
                else -> whyText(ui.why)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(status, style = NidooTheme.type.body, modifier = Modifier.weight(1f))
                when {
                    ui.boost != null || ui.holdUntil != null -> TextButton(onClick = onCancel) { Text(stringResource(Res.string.climat_cancel)) }
                    ui.canBoost -> FilledTonalButton(onClick = onBoost) { Text(stringResource(Res.string.climat_boost)) }
                }
            }
        }
    }
}

@Composable
private fun durationText(minutes: Int): String = when (val label = BoostDurations.label(minutes)) {
    is DurationLabel.Minutes -> stringResource(Res.string.climat_duration_min, label.minutes)
    is DurationLabel.Hours -> stringResource(Res.string.climat_duration_h, label.hours)
    is DurationLabel.HoursHalf -> stringResource(Res.string.climat_duration_h_half, label.hours)
}

/**
 * The boost sheet: a room target (0.5° steps within the zone's devices' range) and a length, then
 * Start boost, or Update and Cancel while one runs. Buttons wait while [sending].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoostSheet(
    ui: ClimatBannerUi,
    sending: Boolean,
    error: Boolean,
    onStart: (Double, Int) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = currentFormatLocale()
    val nowSec = remember { Clock.System.now().epochSeconds }
    val start = (ui.boost?.target ?: ui.target ?: DEFAULT_BOOST_TARGET).coerceIn(ui.min, ui.max)
    var target by remember(ui.zone) { mutableDoubleStateOf(start) }
    // A running boost reopens on its own length: a preset chip when one is close, else Custom.
    val reopened = remember(ui.zone) { ui.boost?.let { BoostDurations.reopen((it.until - nowSec) / 60) } }
    var custom by remember(ui.zone) { mutableStateOf(reopened?.custom == true) }
    var preset by remember(ui.zone) { mutableIntStateOf(reopened?.takeUnless { it.custom }?.minutes ?: BoostDurations.PRESETS.first()) }
    var customMinutes by remember(ui.zone) { mutableIntStateOf(reopened?.takeIf { it.custom }?.minutes ?: BoostDurations.CUSTOM_START) }
    val minutes = if (custom) customMinutes else preset
    val decrease = stringResource(Res.string.sheet_decrease)
    val increase = stringResource(Res.string.sheet_increase)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(Res.string.climat_boost), style = NidooTheme.type.display.copy(fontSize = 22.sp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                FilledTonalIconButton(
                    onClick = { target = StepMath.stepTemperature(target, -BOOST_STEP, ui.min, ui.max) },
                    enabled = target > ui.min,
                    modifier = Modifier.semantics { contentDescription = decrease },
                ) { Text("−", fontSize = 22.sp) }
                Text(degrees(target, locale), style = NidooTheme.type.display)
                FilledTonalIconButton(
                    onClick = { target = StepMath.stepTemperature(target, BOOST_STEP, ui.min, ui.max) },
                    enabled = target < ui.max,
                    modifier = Modifier.semantics { contentDescription = increase },
                ) { Text("+", fontSize = 22.sp) }
            }
            val presets = listOf(start - 1, start + 1, start + 2).map { it.coerceIn(ui.min, ui.max) }.distinct().filter { it != start }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (preset in presets) {
                    FilterChip(selected = target == preset, onClick = { target = preset }, label = { Text(degrees(preset, locale)) })
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in BoostDurations.PRESETS) {
                    FilterChip(
                        selected = !custom && preset == d,
                        onClick = { preset = d; custom = false },
                        label = { Text(durationText(d)) },
                    )
                }
                FilterChip(selected = custom, onClick = { custom = true }, label = { Text(stringResource(Res.string.climat_duration_custom)) })
            }
            if (custom) {
                val shorter = stringResource(Res.string.climat_duration_shorter)
                val longer = stringResource(Res.string.climat_duration_longer)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilledTonalIconButton(
                        onClick = { customMinutes = BoostDurations.step(customMinutes, -BoostDurations.STEP) },
                        enabled = customMinutes > BoostDurations.MIN,
                        modifier = Modifier.semantics { contentDescription = shorter },
                    ) { Text("−", fontSize = 22.sp) }
                    Text(durationText(customMinutes), style = NidooTheme.type.cardValue)
                    FilledTonalIconButton(
                        onClick = { customMinutes = BoostDurations.step(customMinutes, BoostDurations.STEP) },
                        enabled = customMinutes < BoostDurations.MAX,
                        modifier = Modifier.semantics { contentDescription = longer },
                    ) { Text("+", fontSize = 22.sp) }
                }
            }
            Text(
                stringResource(Res.string.climat_sheet_line, CardFormatter.number(target, locale), clock(nowSec + minutes * 60L)),
                style = NidooTheme.type.body,
            )
            if (error) Text(stringResource(Res.string.climat_error), style = NidooTheme.type.body, color = NidooTheme.colors.warning)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ui.boost != null) {
                    OutlinedButton(onClick = onCancel, enabled = !sending, modifier = Modifier.weight(1f)) {
                        Text(stringResource(Res.string.climat_cancel))
                    }
                }
                Button(onClick = { onStart(target, minutes) }, enabled = !sending, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (ui.boost != null) Res.string.climat_update else Res.string.climat_start))
                }
            }
        }
    }
}
