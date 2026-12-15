package com.gekkotron.nidoo.feature.automations.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gekkotron.nidoo.designsystem.icons.RoomIcon
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.automations_toggle_failed
import com.gekkotron.nidoo.feature.automations.resources.labels_hub_outdated
import com.gekkotron.nidoo.feature.automations.resources.labels_save_failed
import com.gekkotron.nidoo.feature.automations.resources.labels_switch_failed
import com.gekkotron.nidoo.feature.automations.resources.rooms_hub_outdated
import com.gekkotron.nidoo.feature.automations.resources.rooms_move_failed
import com.gekkotron.nidoo.feature.automations.resources.wake_up_hub_outdated
import com.gekkotron.nidoo.feature.automations.resources.wake_up_rename_failed
import com.gekkotron.nidoo.feature.automations.resources.wake_up_rename_hub_outdated
import com.gekkotron.nidoo.feature.automations.resources.wake_up_save_failed
import com.gekkotron.nidoo.flows.FlowDto
import com.gekkotron.nidoo.flows.FlowLabel
import com.gekkotron.nidoo.flows.FlowLabelCatalog
import com.gekkotron.nidoo.flows.FlowsHttpError
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.flows.FlowsSnapshot
import com.gekkotron.nidoo.flows.LabelAction
import com.gekkotron.nidoo.flows.isWakeUp
import com.gekkotron.nidoo.flows.wakeUpTime
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.UNASSIGNED_AREA
import com.gekkotron.nidoo.source.EntitySource
import com.gekkotron.nidoo.transport.LinkState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

class AutomationsViewModel internal constructor(
    private val repo: FlowsRepository,
    areas: Flow<List<Area>>,
    link: Flow<LinkState>,
    dispatcher: CoroutineDispatcher,
) : ViewModel() {
    constructor(repo: FlowsRepository, source: EntitySource) : this(repo, source.areas, source.link, Dispatchers.Default)

    private val selected = MutableStateFlow(ALL_KEY)
    private val selectedLabel = MutableStateFlow<String?>(null)
    private val toast = MutableStateFlow<RoutinesMessage?>(null)

    private val section = MutableStateFlow(RoutineSection.Flows)
    private val editor = MutableStateFlow<AlarmEditor?>(null)
    private val switching = MutableStateFlow(false)
    private val labelEditor = MutableStateFlow<LabelEditor?>(null)

    /** The open room menu: its flow and what it was doing. The rooms and the checked one come from the hub's state. */
    private class MenuRequest(val flowId: String, val flowName: String, val area: String?, val saving: Boolean = false, val error: StringResource? = null)

    private val roomMenu = MutableStateFlow<MenuRequest?>(null)

    /** The screen built from the hub's state, with the ids of every flow (an editor closes when its flow goes). */
    private val base: Flow<Pair<AutomationsUiState, Set<String>>> =
        combine(repo.flows, areas, link, selected, selectedLabel) { snap, areaList, linkState, sel, label ->
            build(snap, areaList, linkState !is LinkState.Connected, sel, label) to snap.flows.mapTo(HashSet()) { it.id }
        }

    private val overlays = combine(section, editor, labelEditor, switching, toast) { sec, ed, labels, busy, msg ->
        Overlays(sec, ed, labels, busy, msg, menu = null)
    }.combine(roomMenu) { o, menu -> o.copy(menu = menu) }

    private data class Overlays(
        val section: RoutineSection,
        val editor: AlarmEditor?,
        val labelEditor: LabelEditor?,
        val switching: Boolean,
        val toast: RoutinesMessage?,
        val menu: MenuRequest?,
    )

    val state: StateFlow<AutomationsUiState> =
        combine(base, overlays) { (ui, flowIds), o ->
            ui.copy(
                section = o.section,
                toast = o.toast,
                // The editors close when their alarm or flow disappears from the hub.
                editor = o.editor?.takeIf { e -> ui.alarms.any { it.id == e.id } },
                labelEditor = o.labelEditor?.takeIf { e -> e.flowId in flowIds },
                labelSwitch = if (o.switching) ui.labelSwitch?.disabled() else ui.labelSwitch,
                roomMenu = o.menu?.takeIf { it.flowId in flowIds }?.let { m ->
                    RoomMenu(
                        flowId = m.flowId,
                        flowName = m.flowName,
                        rooms = ui.rooms,
                        current = m.area?.takeIf { a -> ui.rooms.any { it.id == a } },
                        canEditLabels = ui.labelChips.isNotEmpty() && !ui.isOffline,
                        saving = m.saving,
                        error = m.error,
                    )
                },
            )
        }
            .flowOn(dispatcher)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                AutomationsUiState(true, false, listOf(AutomationChip.All), ALL_KEY, emptyList(), null),
            )

    fun onChipSelected(key: String) = selected.update { key }

    /** [id] null (or the "all labels" chip) shows every flow. */
    fun onLabelSelected(id: String?) = selectedLabel.update { id?.takeIf { it != ALL_KEY } }

    /** Picks [labelId] in its choice. */
    fun onLabelPicked(labelId: String) = switchLabel(labelId, LabelAction.Pick)

    /** Turns every flow carrying [labelId] on or off. */
    fun onLabelTurnedAll(labelId: String, on: Boolean) = switchLabel(labelId, if (on) LabelAction.On else LabelAction.Off)

    private fun switchLabel(labelId: String, action: LabelAction) {
        val catalog = repo.flows.value.catalog
        val label = catalog.label(labelId) ?: return
        if (state.value.isOffline || action == LabelAction.Pick && !catalog.canPick(labelId)) return
        if (!switching.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                repo.switchLabel(labelId, action).fold(
                    onSuccess = { r ->
                        toast.value = RoutinesMessage.LabelSwitched(label.name, action, r.enabled.size, r.disabled.size, r.skipped)
                    },
                    onFailure = { err ->
                        toast.value = RoutinesMessage.Text(if (err.isHubTooOld()) Res.string.labels_hub_outdated else Res.string.labels_switch_failed)
                    },
                )
            } finally {
                switching.value = false
            }
        }
    }

    /** Opens the labels sheet of flow [id]: only online, and only when the hub has labels to pick from. */
    fun onEditLabels(id: String) {
        val snap = repo.flows.value
        if (state.value.isOffline || snap.catalog.isEmpty) return
        val flow = snap.flows.firstOrNull { it.id == id } ?: return
        val options = snap.catalog.ordered.map { it.toUi() }
        labelEditor.value = LabelEditor(flow.id, flow.name, options, flow.labels.filter { l -> options.any { it.id == l } }.toSet())
    }

    fun onLabelEditorToggled(labelId: String) = labelEditor.update { e ->
        if (e == null || e.saving) e else e.copy(selected = if (labelId in e.selected) e.selected - labelId else e.selected + labelId, error = null)
    }

    fun onLabelEditorDismissed() = labelEditor.update { null }

    fun onLabelEditorSave() {
        val e = labelEditor.value ?: return
        if (e.saving) return
        // Labels the catalog no longer has stay on the flow, as the web UI keeps them.
        val kept = repo.flows.value.flows.firstOrNull { it.id == e.flowId }?.labels.orEmpty().filter { l -> e.options.none { it.id == l } }
        labelEditor.value = e.copy(saving = true, error = null)
        viewModelScope.launch {
            repo.setLabels(e.flowId, (kept + e.selected).distinct().sorted()).fold(
                onSuccess = { labelEditor.update { cur -> if (cur?.flowId == e.flowId) null else cur } },
                onFailure = { err ->
                    val res = if (err.isHubTooOld()) Res.string.labels_hub_outdated else Res.string.labels_save_failed
                    labelEditor.update { cur -> if (cur?.flowId == e.flowId) cur.copy(saving = false, error = res) else cur }
                },
            )
        }
    }

    /** Opens the room menu of flow [id]; only online. */
    fun onRoomMenu(id: String) {
        if (state.value.isOffline) return
        val flow = repo.flows.value.flows.firstOrNull { it.id == id } ?: return
        roomMenu.value = MenuRequest(flow.id, flow.name, flow.area)
    }

    /** Moves the open menu's flow to room [areaId], or to none with null; picking the checked room just closes. */
    fun onRoomPicked(areaId: String?) {
        val shown = state.value.roomMenu ?: return
        val request = roomMenu.value ?: return
        if (request.saving || request.flowId != shown.flowId) return
        if (areaId == shown.current) {
            roomMenu.value = null
            return
        }
        roomMenu.value = MenuRequest(request.flowId, request.flowName, request.area, saving = true)
        viewModelScope.launch {
            repo.setArea(request.flowId, areaId).fold(
                onSuccess = { roomMenu.update { cur -> if (cur?.flowId == request.flowId) null else cur } },
                onFailure = { err ->
                    val res = if (err.isHubTooOld()) Res.string.rooms_hub_outdated else Res.string.rooms_move_failed
                    roomMenu.update { cur ->
                        if (cur?.flowId == request.flowId) MenuRequest(cur.flowId, cur.flowName, cur.area, error = res) else cur
                    }
                },
            )
        }
    }

    fun onRoomMenuDismissed() = roomMenu.update { null }

    /** Swaps the room menu for the labels sheet of the same flow. */
    fun onRoomMenuEditLabels() {
        val request = roomMenu.value ?: return
        if (request.saving) return
        roomMenu.value = null
        onEditLabels(request.flowId)
    }

    fun onToastShown() = toast.update { null }

    fun onSectionSelected(section: RoutineSection) = this.section.update { section }

    fun onAlarmTapped(id: String) {
        val s = state.value
        if (s.isOffline) return
        val row = s.alarms.firstOrNull { it.id == id } ?: return
        val time = row.time ?: return
        editor.value = AlarmEditor(row.id, row.name, time.hour, time.minute, time.days.toSet())
    }

    fun onEditorTime(hour: Int, minute: Int) = editor.update { e ->
        if (e == null || e.saving) e else e.copy(hour = hour, minute = minute, error = null)
    }

    fun onEditorDayToggled(day: Int) = editor.update { e ->
        if (e == null || e.saving) e else e.copy(days = if (day in e.days) e.days - day else e.days + day, error = null)
    }

    fun onEditorName(name: String) = editor.update { e ->
        if (e == null || e.saving) e else e.copy(name = name, error = null)
    }

    fun onEditorDismissed() = editor.update { null }

    /**
     * Re-times the alarm, then renames it when its name changed. The rename goes last so the typed name wins over the
     * hub's rule that a default name ("Wake-up 07:00") follows the new time.
     */
    fun onEditorSave() {
        val e = editor.value ?: return
        if (!e.canSave) return
        editor.value = e.copy(saving = true, error = null)
        viewModelScope.launch {
            val retimed = repo.setWakeUp(e.id, e.hour, e.minute, e.days.sorted())
            val newName = e.renameTo
            val error = when {
                retimed.isFailure ->
                    if (retimed.exceptionOrNull()!!.isHubTooOld()) Res.string.wake_up_hub_outdated else Res.string.wake_up_save_failed
                newName != null -> repo.rename(e.id, newName).exceptionOrNull()?.let { err ->
                    // The new time is already saved: say only the name failed.
                    if (err.isHubTooOld()) Res.string.wake_up_rename_hub_outdated else Res.string.wake_up_rename_failed
                }
                else -> null
            }
            editor.update { cur ->
                when {
                    cur?.id != e.id -> cur
                    error == null -> null
                    else -> cur.copy(saving = false, error = error)
                }
            }
        }
    }

    fun onToggle(id: String, enabled: Boolean) {
        if (state.value.isOffline || id in repo.flows.value.inFlight) return
        viewModelScope.launch {
            repo.setEnabled(id, enabled).onFailure { toast.value = RoutinesMessage.Text(Res.string.automations_toggle_failed) }
        }
    }

    private fun build(
        snap: FlowsSnapshot,
        areaList: List<Area>,
        offline: Boolean,
        sel: String,
        label: String?,
    ): AutomationsUiState {
        val catalog = snap.catalog
        val labelKey = label?.takeIf { catalog.label(it) != null }
        val everyPlain = snap.flows.filterNot { it.isWakeUp }
        // The label filter narrows the rows; the room chips stay those of every flow.
        val plain = if (labelKey == null) everyPlain else everyPlain.filter { labelKey in it.labels }
        val rooms = areaList.filter { it.id != UNASSIGNED_AREA }
        val byId = rooms.withIndex().associate { (i, a) -> a.id to (i to a) }
        // A flow is unassigned when its area is null, blank, or not one of the source's rooms.
        fun roomOf(area: String?) = area?.takeIf { it.isNotBlank() }?.let { byId[it] }
        val hasUnassigned = everyPlain.any { roomOf(it.area) == null }
        val chips = buildList {
            add(AutomationChip.All)
            // Only rooms with at least one flow, like Home only shows rooms in use.
            val used = everyPlain.mapNotNull { roomOf(it.area)?.second?.id }.toSet()
            rooms.filter { it.id in used }.forEach { add(AutomationChip.Room(it.id, it.name)) }
            if (hasUnassigned) add(AutomationChip.Unassigned)
        }
        val selectedKey = if (chips.any { it.key == sel }) sel else ALL_KEY

        fun row(f: FlowDto, label: AreaLabel?) = AutomationRow(
            id = f.id,
            name = f.name,
            area = label,
            enabled = f.enabled,
            toggleEnabled = !offline && f.id !in snap.inFlight,
            labels = catalog.ordered.filter { it.id in f.labels }.map { it.toUi() },
            canEditLabels = !offline && !catalog.isEmpty,
            canMove = !offline,
        )

        val rows = when (selectedKey) {
            ALL_KEY -> plain
                .sortedWith(
                    compareBy<FlowDto> { roomOf(it.area)?.first ?: Int.MAX_VALUE }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.id },
                )
                .map { f -> row(f, roomOf(f.area)?.let { AreaLabel.Named(it.second.name) } ?: AreaLabel.Unassigned) }
            UNASSIGNED_AREA -> plain.filter { roomOf(it.area) == null }.map { row(it, null) }
            else -> plain.filter { roomOf(it.area)?.second?.id == selectedKey }.map { row(it, null) }
        }
        val alarms = snap.flows.filter { it.isWakeUp }
            .map { f ->
                AlarmRow(f.id, f.name, f.wakeUpTime(), f.enabled, toggleEnabled = !offline && f.id !in snap.inFlight)
            }
            .sortedWith(
                compareBy<AlarmRow> { it.time == null }
                    .thenBy { it.time?.hour ?: 0 }
                    .thenBy { it.time?.minute ?: 0 }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.id },
            )
        return AutomationsUiState(
            isLoading = !offline && !snap.isSettled,
            isOffline = offline,
            chips = chips,
            selectedChipKey = selectedKey,
            rows = rows,
            toast = null,
            alarms = alarms,
            labelChips = catalog.ordered.map { it.toUi() },
            selectedLabel = labelKey,
            labelSwitch = labelKey?.let { switchFor(catalog, it, enabled = !offline) },
            rooms = rooms.map { RoomOption(it.id, it.name, RoomIcon.of(it.icon, it.name)) },
        )
    }

    private fun switchFor(catalog: FlowLabelCatalog, labelId: String, enabled: Boolean): LabelSwitchUi {
        val choice = catalog.choiceOf(labelId)
        return if (choice == null) {
            LabelSwitchUi.Standalone(catalog.label(labelId)!!.toUi(), enabled)
        } else {
            val options = catalog.labelsOf(choice.id)
            LabelSwitchUi.Choice(choice.name, options.map { it.toUi() }, choice.current, canPick = options.size >= 2, enabled = enabled)
        }
    }
}

private fun FlowLabel.toUi() = LabelUi(id, name, color)

private fun LabelSwitchUi.disabled(): LabelSwitchUi = when (this) {
    is LabelSwitchUi.Choice -> copy(enabled = false)
    is LabelSwitchUi.Standalone -> copy(enabled = false)
}

/** A hub older than a route (labels, rooms, wake-up, renaming) answers it with 404. */
private fun Throwable.isHubTooOld() = this is FlowsHttpError && status == 404
