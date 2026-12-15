package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.alarm.AlarmControls
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.currentFormatLocale
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.designsystem.charts.HistoryIconButton
import com.gekkotron.nidoo.designsystem.charts.HistoryTrendStrip
import com.gekkotron.nidoo.designsystem.charts.SparkSeries
import com.gekkotron.nidoo.history.HistoryTrend
import com.gekkotron.nidoo.feature.home.presentation.CardFormatter
import com.gekkotron.nidoo.feature.home.presentation.CardUi
import com.gekkotron.nidoo.feature.home.presentation.CardValue
import com.gekkotron.nidoo.feature.home.presentation.EffectNames
import com.gekkotron.nidoo.feature.home.presentation.hasColor
import com.gekkotron.nidoo.feature.home.presentation.StepMath
import com.gekkotron.nidoo.feature.home.presentation.parseTint
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.Hs
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.StateValue
import com.gekkotron.nidoo.model.lightOnCommand
import kotlin.math.roundToInt

/** Quiet time after the last +/- tap before the setpoint goes out: a burst of taps sends one command. */
internal const val SETPOINT_DEBOUNCE_MS = 600L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ControlSheet(
    card: CardUi,
    onSend: (String, Command) -> Unit,
    onCustomize: () -> Unit,
    onDismiss: () -> Unit,
    onOpenHistory: (() -> Unit)? = null,
    onSendGroup: (String, Command) -> Unit = { _, _ -> },
    onCustomizeMember: (String) -> Unit = {},
    /** The card's last 24 hours for the mini curve under the title; null draws none. */
    loadTrend: (suspend (String) -> HistoryTrend?)? = null,
) {
    val send: (Command) -> Unit = { onSend(card.id, it) }
    // History first: on Home, dismissing a member's sheet reopens its group, which history must not sit under.
    val openHistory = onOpenHistory?.takeIf { card.hasHistory }?.let { open -> { open(); onDismiss() } }
    // A playing media player's sheet takes its cover's colour, like its card (media player spec, Android).
    val tint = (card.value as? CardValue.MediaPlayer)?.takeIf { card.available && it.state != "idle" }?.let { parseTint(it.color) }
    // Fully expanded and scrollable, so every control stays reachable at 200 % font or in landscape (spec §5.3).
    TintedSheetColors(tint) { ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = tint ?: BottomSheetDefaults.ContainerColor,
        contentColor = if (tint != null) Color.White else contentColorFor(BottomSheetDefaults.ContainerColor),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (card.isGroup) {
                Text(groupName(card), style = NidooTheme.type.display.copy(fontSize = 22.sp))
                GroupControls(card, onSend, onSendGroup, onCustomizeMember)
            } else {
                // History sits beside the title, so it is in view without scrolling past the controls.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(card.name, style = NidooTheme.type.display.copy(fontSize = 22.sp), modifier = Modifier.weight(1f))
                    if (openHistory != null) HistoryIconButton(openHistory, stringResource(Res.string.sheet_history))
                }
                // The card leads with the setpoint, which the climate controls below already show: the room temperature is more useful here.
                val header = (card.value as? CardValue.Climate)?.takeIf { card.kind == Kind.CLIMATE }?.copy(target = null) ?: card.value
                // A media player's controls show the song: the line under the name only says whether it plays.
                val headerText = (header as? CardValue.MediaPlayer)?.let { mediaStateText(it.state) } ?: cardValueText(header, card.kind)
                Text(headerText, style = NidooTheme.type.body)
                if (openHistory != null && loadTrend != null) {
                    HistoryTrendStrip(
                        key = card.id,
                        load = { loadTrend(card.id)?.let { SparkSeries(it.values, it.step) } },
                        label = stringResource(Res.string.sheet_trend_24h),
                        contentDescription = stringResource(Res.string.sheet_trend_description, card.name),
                        onClick = openHistory,
                    )
                }
                when (card.kind) {
                    Kind.LIGHT -> LightControls(card, onSend)
                    Kind.COVER -> CoverControls(card, send)
                    Kind.CLIMATE -> ClimateControls(card, send)
                    Kind.NUMBER -> NumberControls(card, send)
                    Kind.SELECT -> SelectControls(card, send)
                    Kind.ALARM_PANEL -> AlarmControls((card.state as? StateValue.Alarm)?.state, card.available, card.capabilities, send)
                    Kind.VACUUM -> VacuumControls(card, send)
                    Kind.WATER_HEATER -> WaterHeaterControls(card, send) { id, cmd -> onSend(id, cmd) }
                    Kind.MEDIA_PLAYER -> MediaPlayerControls(card, send)
                    else -> Unit
                }
            }
            TextButton(onClick = onCustomize, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (card.isGroup) Res.string.sheet_customize_group else Res.string.sheet_customize))
            }
        }
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightControls(card: CardUi, onSend: (String, Command) -> Unit) {
    val light = card.state as? StateValue.Light
    val send: (Command) -> Unit = { onSend(card.id, it) }
    Row(Modifier.fillMaxWidth().heightIn(min = NidooDimens.minTouch), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.sheet_power), Modifier.weight(1f))
        Switch(checked = light?.on == true, onCheckedChange = { send(if (it) lightOnCommand(card.ui, card.capabilities) else Command.TurnOff) })
    }
    if (card.capabilities.brightness) {
        val slider = rememberSliderValue((light?.brightness ?: 255).toFloat())
        BrightnessSlider(
            value = slider.value,
            onValueChange = slider::drag,
            onValueChangeFinished = { send(Command.TurnOn(brightness = slider.release().roundToInt())) },
        )
    }
    if (card.capabilities.effects.isNotEmpty()) {
        Text(stringResource(Res.string.sheet_effect))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (effect in card.capabilities.effects) {
                FilterChip(
                    selected = light?.effect == effect,
                    onClick = { send(Command.TurnOn(effect = effect)) },
                    label = { Text(EffectNames.label(effect)) },
                )
            }
        }
    }
    for (companion in card.companions) {
        Text(companion.name)
        when (companion.kind) {
            Kind.NUMBER -> NumberControls(companion) { onSend(companion.id, it) }
            Kind.SELECT -> SelectControls(companion) { onSend(companion.id, it) }
            else -> Unit
        }
    }
    if (card.capabilities.hasColor) {
        Text(stringResource(Res.string.sheet_color))
        HueWheel(light?.color, onPick = { send(Command.TurnOn(color = it)) })
        FilterChip(
            selected = (light?.color?.saturation ?: 1.0) < 0.02,
            onClick = { send(Command.TurnOn(color = Hs(0.0, 0.0))) },
            label = { Text(stringResource(Res.string.sheet_color_white)) },
        )
    }
}

@Composable
private fun CoverControls(card: CardUi, onSend: (Command) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onClick = { onSend(Command.Open) }, Modifier.weight(1f)) { Text(stringResource(Res.string.sheet_open)) }
        FilledTonalButton(onClick = { onSend(Command.Stop) }, Modifier.weight(1f)) { Text(stringResource(Res.string.sheet_stop)) }
        FilledTonalButton(onClick = { onSend(Command.Close) }, Modifier.weight(1f)) { Text(stringResource(Res.string.sheet_close)) }
    }
    if (card.capabilities.position) {
        val position = (card.state as? StateValue.Cover)?.position ?: 0
        val slider = rememberSliderValue(position.toFloat())
        Text(stringResource(Res.string.sheet_position))
        Slider(
            value = slider.value,
            onValueChange = slider::drag,
            valueRange = 0f..100f,
            steps = 19,
            onValueChangeFinished = { onSend(Command.SetPosition(slider.release().roundToInt())) },
        )
    }
}

@Composable
internal fun NumberControls(card: CardUi, onSend: (Command) -> Unit) {
    val caps = card.capabilities
    val min = caps.min ?: 0.0
    val max = caps.max ?: 100.0
    val step = caps.step ?: 1.0
    val current = (card.state as? StateValue.Numeric)?.value ?: min
    val slider = rememberSliderValue(current.toFloat())
    val steps = ((max - min) / step).roundToInt() - 1
    val locale = currentFormatLocale()
    Text(
        listOfNotNull(CardFormatter.number(StepMath.snap(slider.value.toDouble(), min, step), locale), card.unit).joinToString(" "),
        style = NidooTheme.type.display,
    )
    Slider(
        value = slider.value,
        onValueChange = slider::drag,
        valueRange = min.toFloat()..max.toFloat(),
        steps = if (steps in 0..200) steps else 0,
        onValueChangeFinished = { onSend(Command.SetNumber(StepMath.snap(slider.release().toDouble(), min, step))) },
    )
}

@Composable
private fun SelectControls(card: CardUi, onSend: (Command) -> Unit) {
    val current = (card.state as? StateValue.Text)?.value
    for (option in card.capabilities.options) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = NidooDimens.minTouch)
                .selectable(selected = option == current, role = Role.RadioButton) { onSend(Command.SelectOption(option)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = option == current, onClick = null)
            Text(option, Modifier.padding(start = 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VacuumControls(card: CardUi, onSend: (Command) -> Unit) {
    val vacuum = card.state as? StateValue.Vacuum
    val actions = card.capabilities.vacuumActions
    // Start turns into Pause while cleaning, when the vacuum can pause
    val primary = if (vacuum?.state == "cleaning" && "pause" in actions) "pause" else "start"
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (primary in actions) {
            Button(onClick = { onSend(Command.VacuumAction(primary)) }, enabled = card.available) { Text(stringResource(vacuumActionLabel(primary))) }
        }
        for (action in listOf("stop", "return_to_base", "locate")) {
            if (action in actions) {
                FilledTonalButton(onClick = { onSend(Command.VacuumAction(action)) }, enabled = card.available) {
                    Text(stringResource(vacuumActionLabel(action)))
                }
            }
        }
    }
    if (card.capabilities.fanSpeeds.isNotEmpty()) {
        Text(stringResource(Res.string.sheet_suction))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (speed in card.capabilities.fanSpeeds) {
                FilterChip(
                    selected = vacuum?.fanSpeed == speed,
                    onClick = { onSend(Command.SetFanSpeed(speed)) },
                    enabled = card.available,
                    label = { Text(speed) },
                )
            }
        }
    }
}
