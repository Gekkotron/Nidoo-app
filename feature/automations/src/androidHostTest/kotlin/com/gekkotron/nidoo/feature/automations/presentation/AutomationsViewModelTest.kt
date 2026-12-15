package com.gekkotron.nidoo.feature.automations.presentation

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
import com.gekkotron.nidoo.flows.FLOW_NAME_MAX_LENGTH
import com.gekkotron.nidoo.flows.FlowsClient
import com.gekkotron.nidoo.flows.FlowsHttpError
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.flows.LabelAction
import com.gekkotron.nidoo.flows.LabelSwitchResult
import com.gekkotron.nidoo.flows.SkippedFlow
import com.gekkotron.nidoo.flows.WakeUpTime
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.UNASSIGNED_AREA
import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.TransportMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

private class FakeFlowsClient : FlowsClient {
    val calls = mutableListOf<Pair<String, Boolean>>()
    var gate: CompletableDeferred<Result<Unit>>? = null
    var result: Result<Unit> = Result.success(Unit)

    val wakeUps = mutableListOf<List<Any>>()
    var wakeUpGate: CompletableDeferred<Result<Unit>>? = null
    var wakeUpResult: Result<Unit> = Result.success(Unit)

    override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> {
        calls += id to enabled
        return gate?.await() ?: result
    }

    override suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>): Result<Unit> {
        wakeUps += listOf(id, hour, minute, days)
        return wakeUpGate?.await() ?: wakeUpResult
    }

    val renames = mutableListOf<Pair<String, String>>()
    var renameResult: Result<Unit> = Result.success(Unit)

    override suspend fun rename(id: String, name: String): Result<Unit> {
        renames += id to name
        return renameResult
    }

    val labelWrites = mutableListOf<Pair<String, List<String>>>()
    var labelsResult: Result<Unit> = Result.success(Unit)
    val switches = mutableListOf<Pair<String, LabelAction>>()
    var switchGate: CompletableDeferred<Result<LabelSwitchResult>>? = null
    var switchResult: Result<LabelSwitchResult>? = null

    override suspend fun setLabels(id: String, labels: List<String>): Result<Unit> {
        labelWrites += id to labels
        return labelsResult
    }

    val areaWrites = mutableListOf<Pair<String, String?>>()
    var areaGate: CompletableDeferred<Result<Unit>>? = null
    var areaResult: Result<Unit> = Result.success(Unit)

    override suspend fun setArea(id: String, area: String?): Result<Unit> {
        areaWrites += id to area
        return areaGate?.await() ?: areaResult
    }

    override suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> {
        switches += label to action
        return switchGate?.await() ?: switchResult ?: Result.success(LabelSwitchResult(label, action.wire))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AutomationsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val client = FakeFlowsClient()
    private val areas = MutableStateFlow(listOf(Area("living", "Living room"), Area("kitchen", "Kitchen")))
    private val link = MutableStateFlow<LinkState>(LinkState.Connected(TransportMode.DEMO))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.vm(): Pair<AutomationsViewModel, FlowsRepository> {
        val repo = FlowsRepository(client, backgroundScope)
        val vm = AutomationsViewModel(repo, areas, link, dispatcher)
        backgroundScope.launch { vm.state.collect {} }
        return vm to repo
    }

    private fun FlowsRepository.flow(id: String, name: String, area: String? = null, enabled: Boolean = true) {
        val a = area?.let { ""","area":"$it"""" } ?: ""
        onRetained(id, """{"id":"$id","name":"$name","enabled":$enabled$a}""")
    }

    @Test
    fun `loading state before settle`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.markLinkUp()
        assertTrue(vm.state.value.isLoading)
        assertTrue(vm.state.value.rows.isEmpty())
    }

    @Test
    fun `empty state after settle with no flows`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.markLinkUp()
        testScheduler.advanceTimeBy(2_001)
        assertFalse(vm.state.value.isLoading)
        assertTrue(vm.state.value.rows.isEmpty())
        assertEquals(listOf<AutomationChip>(AutomationChip.All), vm.state.value.chips.take(1))
    }

    @Test
    fun `rows ordered by area position when All chip selected`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "Zeta", "living")
        repo.flow("b", "alpha", "kitchen")
        repo.flow("c", "Beta", "living")
        repo.flow("d", "Orphan")
        val s = vm.state.value
        assertEquals(listOf("c", "a", "b", "d"), s.rows.map { it.id })
        assertEquals(AreaLabel.Named("Living room"), s.rows[0].area)
        assertEquals(AreaLabel.Unassigned, s.rows[3].area)
    }

    @Test
    fun `rows for a selected area hide the area label`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        repo.flow("b", "B", "kitchen")
        vm.onChipSelected("living")
        assertEquals(listOf("a"), vm.state.value.rows.map { it.id })
        assertNull(vm.state.value.rows.single().area)
    }

    @Test
    fun `flow with unknown area id falls into Unassigned bucket`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "garage")
        assertTrue(AutomationChip.Unassigned in vm.state.value.chips)
        vm.onChipSelected(UNASSIGNED_AREA)
        assertEquals(listOf("a"), vm.state.value.rows.map { it.id })
        assertNull(vm.state.value.rows.single().area)
    }

    @Test
    fun `flow with area=null falls into Unassigned bucket`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A")
        repo.flow("b", "B", "kitchen")
        repo.flow("c", "C", "living")
        assertEquals(
            listOf(AutomationChip.All, AutomationChip.Room("living", "Living room"), AutomationChip.Room("kitchen", "Kitchen"), AutomationChip.Unassigned),
            vm.state.value.chips,
        )
    }

    @Test
    fun `a room without flows gets no chip`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        assertEquals(listOf("__all__", "living"), vm.state.value.chips.map { it.key })
    }

    @Test
    fun `no Unassigned chip when every flow has a room`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        assertFalse(AutomationChip.Unassigned in vm.state.value.chips)
    }

    @Test
    fun `chip list excludes the source's own Unassigned area`() = runTest(dispatcher) {
        areas.value = areas.value + Area(UNASSIGNED_AREA, "Unassigned")
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        repo.flow("b", "B", "kitchen")
        assertEquals(listOf("__all__", "living", "kitchen"), vm.state.value.chips.map { it.key })
    }

    @Test
    fun `vanished selected chip falls back to All`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        repo.flow("b", "B", "kitchen")
        vm.onChipSelected("kitchen")
        assertEquals("kitchen", vm.state.value.selectedChipKey)
        repo.onRetained("b", null)
        assertEquals(ALL_KEY, vm.state.value.selectedChipKey)
        assertEquals(listOf("a"), vm.state.value.rows.map { it.id })
    }

    @Test
    fun `offline state disables toggles and surfaces the offline banner`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        link.value = LinkState.Reconnecting(1)
        val s = vm.state.value
        assertTrue(s.isOffline)
        assertFalse(s.rows.single().toggleEnabled)
        vm.onToggle("a", false)
        assertTrue(client.calls.isEmpty())
    }

    @Test
    fun `offline never shows loading`() = runTest(dispatcher) {
        link.value = LinkState.Reconnecting(1)
        val (vm, _) = vm()
        assertTrue(vm.state.value.isOffline)
        assertFalse(vm.state.value.isLoading)
    }

    @Test
    fun `toggle flips optimistically and clears when the repo succeeds`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        client.gate = CompletableDeferred()
        vm.onToggle("a", false)
        assertFalse(vm.state.value.rows.single().enabled)
        assertFalse(vm.state.value.rows.single().toggleEnabled)
        client.gate!!.complete(Result.success(Unit))
        assertFalse(vm.state.value.rows.single().enabled)
        assertTrue(vm.state.value.rows.single().toggleEnabled)
        assertNull(vm.state.value.toast)
    }

    @Test
    fun `toggle reverts and sets toast when the repo fails`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        client.result = Result.failure(RuntimeException("boom"))
        vm.onToggle("a", false)
        assertTrue(vm.state.value.rows.single().enabled)
        assertEquals(RoutinesMessage.Text(Res.string.automations_toggle_failed), vm.state.value.toast)
        vm.onToastShown()
        assertNull(vm.state.value.toast)
    }

    @Test
    fun `rapid toggle presses on the same row are ignored while in-flight`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        client.gate = CompletableDeferred()
        vm.onToggle("a", false)
        vm.onToggle("a", true)
        assertEquals(listOf("a" to false), client.calls)
        client.gate!!.complete(Result.success(Unit))
    }

    @Test
    fun `retained echo during in-flight toggle resolves to server truth`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        client.gate = CompletableDeferred()
        vm.onToggle("a", false)
        repo.flow("a", "A", "living", enabled = true)
        client.gate!!.complete(Result.success(Unit))
        assertTrue(vm.state.value.rows.single().enabled)
    }

    private fun FlowsRepository.alarm(
        id: String,
        name: String = id,
        wakeUp: String? = """{"version":1,"hour":7,"minute":30,"days":[1,2,3,4,5]}""",
        area: String? = null,
    ) {
        val w = wakeUp?.let { ""","wake_up":$it""" } ?: ""
        val a = area?.let { ""","area":"$it"""" } ?: ""
        onRetained(id, """{"id":"$id","name":"$name","labels":["wake-up"]$a$w}""")
    }

    @Test
    fun `alarms leave the flows section`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "Evening", "living")
        repo.alarm("wake-up-1", "Weekdays", area = "kitchen")
        val s = vm.state.value
        assertEquals(listOf("a"), s.rows.map { it.id })
        assertEquals(listOf("wake-up-1"), s.alarms.map { it.id })
        // The alarm's room ("kitchen") gets no chip: chips come from plain flows only.
        assertEquals(listOf("__all__", "living"), s.chips.map { it.key })
    }

    @Test
    fun `alarm row carries its time`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        val row = vm.state.value.alarms.single()
        assertEquals(WakeUpTime(7, 30, listOf(1, 2, 3, 4, 5)), row.time)
        assertEquals("Weekdays", row.name)
        assertTrue(row.enabled)
        assertTrue(row.toggleEnabled)
    }

    @Test
    fun `alarms are sorted by time then name with unreadable ones last`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("broken", "A broken", wakeUp = "\"x\"")
        repo.alarm("late", "Late", wakeUp = """{"hour":9,"minute":0,"days":[0]}""")
        repo.alarm("b", "B early", wakeUp = """{"hour":6,"minute":0,"days":[0]}""")
        repo.alarm("a", "A early", wakeUp = """{"hour":6,"minute":0,"days":[0]}""")
        assertEquals(listOf("a", "b", "late", "broken"), vm.state.value.alarms.map { it.id })
    }

    @Test
    fun `unreadable alarm has no time and does not open`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", wakeUp = null)
        assertNull(vm.state.value.alarms.single().time)
        vm.onAlarmTapped("w")
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `tapping an alarm opens the editor with its values`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        assertEquals(AlarmEditor("w", "Weekdays", 7, 30, setOf(1, 2, 3, 4, 5)), vm.state.value.editor)
    }

    @Test
    fun `offline tapping an alarm does nothing`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        link.value = LinkState.Reconnecting(1)
        vm.onAlarmTapped("w")
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `the editor keeps its copy when the flow is updated`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        vm.onAlarmTapped("w")
        vm.onEditorTime(5, 10)
        repo.alarm("w", wakeUp = """{"hour":8,"minute":0,"days":[1]}""")
        assertEquals(5, vm.state.value.editor?.hour)
    }

    @Test
    fun `the editor closes when its alarm disappears`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        vm.onAlarmTapped("w")
        repo.onRetained("w", null)
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `toggling the last day off disables save`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", wakeUp = """{"hour":7,"minute":0,"days":[3]}""")
        vm.onAlarmTapped("w")
        vm.onEditorDayToggled(3)
        assertFalse(vm.state.value.editor!!.canSave)
        vm.onEditorSave()
        assertTrue(client.wakeUps.isEmpty())
    }

    @Test
    fun `save sends sorted days and closes`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("wake-up-1", wakeUp = """{"hour":7,"minute":0,"days":[5]}""")
        vm.onAlarmTapped("wake-up-1")
        vm.onEditorTime(6, 15)
        vm.onEditorDayToggled(1)
        client.wakeUpGate = CompletableDeferred()
        vm.onEditorSave()
        assertEquals(listOf<List<Any>>(listOf("wake-up-1", 6, 15, listOf(1, 5))), client.wakeUps)
        assertTrue(vm.state.value.editor!!.saving)
        client.wakeUpGate!!.complete(Result.success(Unit))
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `save 404 keeps the editor with hub outdated`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        vm.onAlarmTapped("w")
        client.wakeUpResult = Result.failure(FlowsHttpError(404))
        vm.onEditorSave()
        val e = vm.state.value.editor!!
        assertEquals(Res.string.wake_up_hub_outdated, e.error)
        assertFalse(e.saving)
    }

    @Test
    fun `save failure keeps the editor with save failed`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        vm.onAlarmTapped("w")
        client.wakeUpResult = Result.failure(FlowsHttpError(422))
        vm.onEditorSave()
        assertEquals(Res.string.wake_up_save_failed, vm.state.value.editor!!.error)
        client.wakeUpResult = Result.failure(RuntimeException("boom"))
        vm.onEditorSave()
        assertEquals(Res.string.wake_up_save_failed, vm.state.value.editor!!.error)
    }

    @Test
    fun `a renamed alarm is retimed then renamed under its trimmed name and the editor closes`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("  Gym days ")
        assertEquals("  Gym days ", vm.state.value.editor!!.name)
        vm.onEditorSave()
        assertEquals(listOf<List<Any>>(listOf("w", 7, 30, listOf(1, 2, 3, 4, 5))), client.wakeUps)
        assertEquals(listOf("w" to "Gym days"), client.renames)
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `an unchanged name - even padded - sends no rename`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName(" Weekdays ")
        vm.onEditorSave()
        assertEquals(1, client.wakeUps.size)
        assertTrue(client.renames.isEmpty())
        assertNull(vm.state.value.editor)
    }

    @Test
    fun `a blank name disables save`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("   ")
        assertFalse(vm.state.value.editor!!.canSave)
        vm.onEditorSave()
        assertTrue(client.wakeUps.isEmpty())
        assertTrue(client.renames.isEmpty())
    }

    @Test
    fun `a failed retime sends no rename`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("Gym")
        client.wakeUpResult = Result.failure(FlowsHttpError(422))
        vm.onEditorSave()
        assertTrue(client.renames.isEmpty())
        assertEquals(Res.string.wake_up_save_failed, vm.state.value.editor!!.error)
    }

    @Test
    fun `a hub without the rename route keeps the editor with rename hub outdated`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("Gym")
        client.renameResult = Result.failure(FlowsHttpError(404))
        vm.onEditorSave()
        val e = vm.state.value.editor!!
        assertEquals(1, client.wakeUps.size)
        assertEquals(Res.string.wake_up_rename_hub_outdated, e.error)
        assertEquals("Gym", e.name)
        assertFalse(e.saving)
    }

    @Test
    fun `a rename refused after a saved retime says the time is saved but not the name`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("Gym")
        client.renameResult = Result.failure(FlowsHttpError(422))
        vm.onEditorSave()
        val e = vm.state.value.editor!!
        assertEquals(1, client.wakeUps.size)
        assertEquals(Res.string.wake_up_rename_failed, e.error)
        assertEquals("Gym", e.name)
        assertFalse(e.saving)
        client.renameResult = Result.failure(RuntimeException("offline"))
        vm.onEditorSave()
        assertEquals(Res.string.wake_up_rename_failed, vm.state.value.editor!!.error)
    }

    @Test
    fun `an overlong name disables save`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        vm.onEditorName("a".repeat(FLOW_NAME_MAX_LENGTH))
        assertTrue(vm.state.value.editor!!.canSave)
        assertFalse(vm.state.value.editor!!.nameTooLong)
        vm.onEditorName("a".repeat(FLOW_NAME_MAX_LENGTH + 1))
        assertTrue(vm.state.value.editor!!.nameTooLong)
        assertFalse(vm.state.value.editor!!.canSave)
        vm.onEditorSave()
        assertTrue(client.wakeUps.isEmpty())
        assertTrue(client.renames.isEmpty())
    }

    @Test
    fun `typing a name clears the error but not while saving`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w", "Weekdays")
        vm.onAlarmTapped("w")
        client.wakeUpResult = Result.failure(FlowsHttpError(422))
        vm.onEditorSave()
        vm.onEditorName("Gym")
        assertNull(vm.state.value.editor!!.error)
        client.wakeUpGate = CompletableDeferred()
        vm.onEditorSave()
        vm.onEditorName("Other")
        assertEquals("Gym", vm.state.value.editor!!.name)
    }

    @Test
    fun `section defaults to flows and switches`() = runTest(dispatcher) {
        val (vm, _) = vm()
        assertEquals(RoutineSection.Flows, vm.state.value.section)
        vm.onSectionSelected(RoutineSection.WakeUp)
        assertEquals(RoutineSection.WakeUp, vm.state.value.section)
    }

    @Test
    fun `dismissing closes the editor`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.alarm("w")
        vm.onAlarmTapped("w")
        vm.onEditorDismissed()
        assertNull(vm.state.value.editor)
    }

    private val catalog =
        """{"labels":[{"id":"holidays","name":"Holidays","color":"green"},{"id":"winter","name":"Winter","color":"blue","choice":"season"},""" +
            """{"id":"summer","name":"Summer","color":"amber","choice":"season"},{"id":"solo","name":"Solo","choice":"lonely"}],""" +
            """"choices":[{"id":"season","name":"Season","current":"winter"},{"id":"lonely","name":"Lonely"}]}"""

    private fun FlowsRepository.labelled(id: String, name: String, area: String?, enabled: Boolean, vararg labels: String) {
        val a = area?.let { ""","area":"$it"""" } ?: ""
        val l = labels.joinToString(",") { "\"$it\"" }
        onRetained(id, """{"id":"$id","name":"$name","enabled":$enabled,"labels":[$l]$a}""")
    }

    private fun TestScope.labelled(): Pair<AutomationsViewModel, FlowsRepository> {
        val (vm, repo) = vm()
        repo.onLabels(catalog)
        repo.labelled("heat", "Heat", "living", true, "winter", "ghost", "holidays")
        repo.labelled("cool", "Cool", "kitchen", false, "summer")
        repo.labelled("plain", "Plain", "living", true)
        return vm to repo
    }

    @Test
    fun `rows carry their catalog labels in catalog order and the filter lists the catalog`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        val s = vm.state.value
        assertEquals(listOf("winter", "summer", "solo", "holidays"), s.labelChips.map { it.id })
        val heat = s.rows.single { it.id == "heat" }
        // An id the catalog lacks ("ghost") is not shown.
        assertEquals(listOf(LabelUi("winter", "Winter", "blue"), LabelUi("holidays", "Holidays", "green")), heat.labels)
        assertTrue(heat.canEditLabels)
        assertNull(s.labelSwitch)
    }

    @Test
    fun `a hub without labels shows no label row, pills, switch or editor`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        val s = vm.state.value
        assertTrue(s.labelChips.isEmpty())
        assertTrue(s.rows.single().labels.isEmpty())
        assertFalse(s.rows.single().canEditLabels)
        vm.onEditLabels("a")
        assertNull(vm.state.value.labelEditor)
    }

    @Test
    fun `the label filter narrows the rows and keeps every room chip`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onLabelSelected("summer")
        val s = vm.state.value
        assertEquals("summer", s.selectedLabel)
        assertEquals(listOf("cool"), s.rows.map { it.id })
        assertEquals(listOf(ALL_KEY, "living", "kitchen"), s.chips.map { it.key })
        vm.onChipSelected("living")
        assertTrue(vm.state.value.rows.isEmpty())
        vm.onLabelSelected(ALL_KEY)
        assertNull(vm.state.value.selectedLabel)
        assertEquals(listOf("heat", "plain"), vm.state.value.rows.map { it.id })
    }

    @Test
    fun `a label the catalog loses clears the filter`() = runTest(dispatcher) {
        val (vm, repo) = labelled()
        vm.onLabelSelected("summer")
        repo.onLabels(null)
        assertNull(vm.state.value.selectedLabel)
        assertEquals(3, vm.state.value.rows.size)
    }

    @Test
    fun `a choice label shows its choice's picker, a standalone one the all on and off switch`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onLabelSelected("summer")
        assertEquals(
            LabelSwitchUi.Choice(
                "Season",
                listOf(LabelUi("winter", "Winter", "blue"), LabelUi("summer", "Summer", "amber")),
                current = "winter",
                canPick = true,
                enabled = true,
            ),
            vm.state.value.labelSwitch,
        )
        vm.onLabelSelected("holidays")
        assertEquals(LabelSwitchUi.Standalone(LabelUi("holidays", "Holidays", "green"), enabled = true), vm.state.value.labelSwitch)
        vm.onLabelSelected("solo")
        assertFalse((vm.state.value.labelSwitch as LabelSwitchUi.Choice).canPick)
    }

    @Test
    fun `picking a label calls the hub, disables the switch meanwhile and reports the counts`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onLabelSelected("summer")
        client.switchGate = CompletableDeferred()
        vm.onLabelPicked("summer")
        assertEquals(listOf("summer" to LabelAction.Pick), client.switches)
        assertFalse(vm.state.value.labelSwitch!!.enabled)
        vm.onLabelPicked("summer")
        assertEquals(1, client.switches.size, "a second press while one runs is ignored")
        val skipped = listOf(SkippedFlow("old", "Old heater", "invalid"))
        client.switchGate!!.complete(Result.success(LabelSwitchResult("summer", "pick", listOf("cool"), listOf("heat"), skipped)))
        assertTrue(vm.state.value.labelSwitch!!.enabled)
        assertEquals(RoutinesMessage.LabelSwitched("Summer", LabelAction.Pick, 1, 1, skipped), vm.state.value.toast)
    }

    @Test
    fun `turning a label on or off switches it and a refused pick is not sent`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onLabelTurnedAll("holidays", true)
        vm.onLabelTurnedAll("holidays", false)
        vm.onLabelPicked("holidays")
        vm.onLabelPicked("solo")
        vm.onLabelPicked("nope")
        assertEquals(listOf("holidays" to LabelAction.On, "holidays" to LabelAction.Off), client.switches)
    }

    @Test
    fun `a failed switch says so, and a hub without the route asks for an update`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        client.switchResult = Result.failure(RuntimeException("boom"))
        vm.onLabelTurnedAll("holidays", true)
        assertEquals(RoutinesMessage.Text(Res.string.labels_switch_failed), vm.state.value.toast)
        client.switchResult = Result.failure(FlowsHttpError(404))
        vm.onLabelTurnedAll("holidays", true)
        assertEquals(RoutinesMessage.Text(Res.string.labels_hub_outdated), vm.state.value.toast)
    }

    @Test
    fun `offline nothing switches and no editor opens`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        link.value = LinkState.Offline("down")
        vm.onLabelSelected("holidays")
        assertFalse(vm.state.value.labelSwitch!!.enabled)
        assertFalse(vm.state.value.rows.single().canEditLabels)
        vm.onLabelTurnedAll("holidays", true)
        vm.onEditLabels("heat")
        assertTrue(client.switches.isEmpty())
        assertNull(vm.state.value.labelEditor)
    }

    @Test
    fun `the labels editor saves the picked labels and keeps the ones the catalog lost`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onEditLabels("heat")
        val editor = vm.state.value.labelEditor!!
        assertEquals("Heat", editor.flowName)
        assertEquals(setOf("winter", "holidays"), editor.selected)
        assertEquals(listOf("winter", "summer", "solo", "holidays"), editor.options.map { it.id })
        vm.onLabelEditorToggled("holidays")
        vm.onLabelEditorToggled("summer")
        vm.onLabelEditorSave()
        assertEquals(listOf("heat" to listOf("ghost", "summer", "winter")), client.labelWrites)
        assertNull(vm.state.value.labelEditor)
    }

    @Test
    fun `a failed labels save keeps the editor open with the reason`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onEditLabels("cool")
        client.labelsResult = Result.failure(FlowsHttpError(404))
        vm.onLabelEditorSave()
        assertEquals(Res.string.labels_hub_outdated, vm.state.value.labelEditor!!.error)
        assertFalse(vm.state.value.labelEditor!!.saving)
        client.labelsResult = Result.failure(RuntimeException("x"))
        vm.onLabelEditorSave()
        assertEquals(Res.string.labels_save_failed, vm.state.value.labelEditor!!.error)
        vm.onLabelEditorDismissed()
        assertNull(vm.state.value.labelEditor)
    }

    @Test
    fun `the labels editor closes when its flow is deleted`() = runTest(dispatcher) {
        val (vm, repo) = labelled()
        vm.onEditLabels("cool")
        repo.onRetained("cool", null)
        assertNull(vm.state.value.labelEditor)
    }

    @Test
    fun `the room menu lists every room with Home's icon and checks the flow's room`() = runTest(dispatcher) {
        areas.value = listOf(Area("living", "Salon"), Area("kitchen", "Kitchen", icon = "garage"), Area(UNASSIGNED_AREA, "Unassigned"))
        val (vm, repo) = vm()
        repo.flow("a", "Morning", "kitchen")
        assertTrue(vm.state.value.rows.single().canMove)
        vm.onRoomMenu("a")
        val menu = vm.state.value.roomMenu!!
        assertEquals("Morning", menu.flowName)
        assertEquals(
            listOf(RoomOption("living", "Salon", RoomIcon.LIVING_ROOM), RoomOption("kitchen", "Kitchen", RoomIcon.GARAGE)),
            menu.rooms,
        )
        assertEquals("kitchen", menu.current)
        assertFalse(menu.canEditLabels)
    }

    @Test
    fun `a flow in a room the house no longer has is in no room`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "attic")
        vm.onRoomMenu("a")
        assertNull(vm.state.value.roomMenu!!.current)
    }

    @Test
    fun `picking a room moves the flow - waits for the hub - then closes`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        vm.onRoomMenu("a")
        client.areaGate = CompletableDeferred()
        vm.onRoomPicked("kitchen")
        assertTrue(vm.state.value.roomMenu!!.saving)
        vm.onRoomPicked("living")
        assertEquals(listOf<Pair<String, String?>>("a" to "kitchen"), client.areaWrites, "a second pick while one runs is ignored")
        client.areaGate!!.complete(Result.success(Unit))
        assertNull(vm.state.value.roomMenu)
    }

    @Test
    fun `no room sends null and the current room sends nothing`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A", "living")
        vm.onRoomMenu("a")
        vm.onRoomPicked("living")
        assertNull(vm.state.value.roomMenu)
        assertTrue(client.areaWrites.isEmpty())
        vm.onRoomMenu("a")
        vm.onRoomPicked(null)
        assertEquals(listOf<Pair<String, String?>>("a" to null), client.areaWrites)
    }

    @Test
    fun `a failed move keeps the menu open with the reason`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A")
        vm.onRoomMenu("a")
        client.areaResult = Result.failure(FlowsHttpError(404))
        vm.onRoomPicked("kitchen")
        assertEquals(Res.string.rooms_hub_outdated, vm.state.value.roomMenu!!.error)
        assertFalse(vm.state.value.roomMenu!!.saving)
        client.areaResult = Result.failure(FlowsHttpError(422))
        vm.onRoomPicked("kitchen")
        assertEquals(Res.string.rooms_move_failed, vm.state.value.roomMenu!!.error)
        vm.onRoomMenuDismissed()
        assertNull(vm.state.value.roomMenu)
    }

    @Test
    fun `offline no room menu opens`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A")
        link.value = LinkState.Offline("down")
        assertFalse(vm.state.value.rows.single().canMove)
        vm.onRoomMenu("a")
        assertNull(vm.state.value.roomMenu)
    }

    @Test
    fun `the room menu closes when its flow is deleted`() = runTest(dispatcher) {
        val (vm, repo) = vm()
        repo.flow("a", "A")
        vm.onRoomMenu("a")
        repo.onRetained("a", null)
        assertNull(vm.state.value.roomMenu)
    }

    @Test
    fun `the room menu hands over to the labels editor when the hub has labels`() = runTest(dispatcher) {
        val (vm, _) = labelled()
        vm.onRoomMenu("heat")
        assertTrue(vm.state.value.roomMenu!!.canEditLabels)
        vm.onRoomMenuEditLabels()
        assertNull(vm.state.value.roomMenu)
        assertEquals("heat", vm.state.value.labelEditor!!.flowId)
    }
}
