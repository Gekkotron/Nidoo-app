package com.gekkotron.nidoo.feature.automations.presentation

import com.gekkotron.nidoo.designsystem.icons.RoomIcon
import com.gekkotron.nidoo.flows.LabelAction
import com.gekkotron.nidoo.flows.SkippedFlow
import com.gekkotron.nidoo.flows.WakeUpTime
import com.gekkotron.nidoo.flows.isFlowNameTooLong
import com.gekkotron.nidoo.model.UNASSIGNED_AREA
import org.jetbrains.compose.resources.StringResource

const val ALL_KEY = "__all__"

/** A filter chip; the screen maps [All] and [Unassigned] to localized labels. */
sealed interface AutomationChip {
    val key: String

    data object All : AutomationChip {
        override val key = ALL_KEY
    }

    data class Room(val id: String, val name: String) : AutomationChip {
        override val key get() = id
    }

    data object Unassigned : AutomationChip {
        override val key = UNASSIGNED_AREA
    }
}

sealed interface AreaLabel {
    data class Named(val name: String) : AreaLabel
    data object Unassigned : AreaLabel
}

/** A label of the hub's catalog as the screen draws it; [color] is the hub's colour name (`blue`, `amber`…). */
data class LabelUi(val id: String, val name: String, val color: String)

/**
 * [area] is set only under the All chip; [toggleEnabled] is false offline or while a request runs. [labels] are the
 * catalog labels the flow carries, in catalog order; [canEditLabels] is false offline or when the hub has no labels.
 * [canMove] (online) lets a long press open the flow's [RoomMenu].
 */
data class AutomationRow(
    val id: String,
    val name: String,
    val area: AreaLabel?,
    val enabled: Boolean,
    val toggleEnabled: Boolean,
    val labels: List<LabelUi> = emptyList(),
    val canEditLabels: Boolean = false,
    val canMove: Boolean = false,
)

/** A room the [RoomMenu] offers, with the icon Home's room card draws. */
data class RoomOption(val id: String, val name: String, val icon: RoomIcon)

/**
 * The sheet a long press opens, like the web UI's ⋯ menu: move the flow to a room (or to none), or open its labels.
 * [rooms] are the house's rooms in Home's order; [current] is the flow's room when it is one of them, else null ("No
 * room" is checked). [saving] while the hub moves it; [error] when it refused.
 */
data class RoomMenu(
    val flowId: String,
    val flowName: String,
    val rooms: List<RoomOption>,
    val current: String?,
    val canEditLabels: Boolean,
    val saving: Boolean = false,
    val error: StringResource? = null,
)

/** The label switch shown above the list while a label filter is on; [enabled] is false offline or while one runs. */
sealed interface LabelSwitchUi {
    val enabled: Boolean

    /** A choice: pick one of [options]; [canPick] is false for a choice of fewer than two labels. */
    data class Choice(
        val name: String,
        val options: List<LabelUi>,
        val current: String?,
        val canPick: Boolean,
        override val enabled: Boolean,
    ) : LabelSwitchUi

    /** A standalone label: turn all its flows on or off. */
    data class Standalone(val label: LabelUi, override val enabled: Boolean) : LabelSwitchUi
}

/** The sheet that sets a flow's labels: a copy taken when it opened. [selected] holds catalog label ids only. */
data class LabelEditor(
    val flowId: String,
    val flowName: String,
    val options: List<LabelUi>,
    val selected: Set<String>,
    val saving: Boolean = false,
    val error: StringResource? = null,
)

/** A one-shot snackbar message. */
sealed interface RoutinesMessage {
    data class Text(val res: StringResource) : RoutinesMessage

    /** A label switch's outcome, worded like the web UI: "Summer picked: 2 on, 2 off." */
    data class LabelSwitched(
        val label: String,
        val action: LabelAction,
        val enabled: Int,
        val disabled: Int,
        val skipped: List<SkippedFlow>,
    ) : RoutinesMessage
}

/** The two halves of the Routines tab. */
enum class RoutineSection { Flows, WakeUp }

/** A wake-up alarm; [time] is null when the hub's `wake_up` could not be read (the row is then not editable). */
data class AlarmRow(
    val id: String,
    val name: String,
    val time: WakeUpTime?,
    val enabled: Boolean,
    val toggleEnabled: Boolean,
)

/**
 * What the edit sheet shows; a copy taken when the row was tapped. [days] is 0 = Sunday .. 6 = Saturday. [name] is the
 * field as typed; [originalName] is the alarm's name when the sheet opened, so Save renames only when it changed.
 */
data class AlarmEditor(
    val id: String,
    val name: String,
    val hour: Int,
    val minute: Int,
    val days: Set<Int>,
    val saving: Boolean = false,
    val error: StringResource? = null,
    val originalName: String = name,
) {
    /** The hub refuses a name over FLOW_NAME_MAX_LENGTH characters, so Save waits for a shorter one. */
    val nameTooLong get() = isFlowNameTooLong(name)

    val canSave get() = days.isNotEmpty() && name.isNotBlank() && !nameTooLong && !saving

    /** The trimmed name to send, or null when it is the one the alarm already has. */
    val renameTo get() = name.trim().takeIf { it != originalName }
}

data class AutomationsUiState(
    val isLoading: Boolean,
    val isOffline: Boolean,
    val chips: List<AutomationChip>,
    val selectedChipKey: String,
    val rows: List<AutomationRow>,
    val toast: RoutinesMessage?,
    val section: RoutineSection = RoutineSection.Flows,
    val alarms: List<AlarmRow> = emptyList(),
    val editor: AlarmEditor? = null,
    /** The catalog's labels, for the filter row; empty for a hub without labels (no row). */
    val labelChips: List<LabelUi> = emptyList(),
    /** The label filter, or null for every flow. */
    val selectedLabel: String? = null,
    val labelSwitch: LabelSwitchUi? = null,
    val labelEditor: LabelEditor? = null,
    /** The house's rooms (Unassigned left out), in Home's order: what the [RoomMenu] offers. */
    val rooms: List<RoomOption> = emptyList(),
    val roomMenu: RoomMenu? = null,
)
