package com.gekkotron.nidoo.feature.automations.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.designsystem.NidooBackground
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.ThemeChoice
import com.gekkotron.nidoo.feature.automations.presentation.ALL_KEY
import com.gekkotron.nidoo.feature.automations.presentation.AlarmEditor
import com.gekkotron.nidoo.feature.automations.presentation.AlarmRow
import com.gekkotron.nidoo.feature.automations.presentation.AreaLabel
import com.gekkotron.nidoo.feature.automations.presentation.AutomationChip
import com.gekkotron.nidoo.feature.automations.presentation.AutomationRow
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsUiState
import com.gekkotron.nidoo.feature.automations.presentation.LabelEditor
import com.gekkotron.nidoo.feature.automations.presentation.LabelSwitchUi
import com.gekkotron.nidoo.feature.automations.presentation.LabelUi
import com.gekkotron.nidoo.feature.automations.presentation.RoutineSection
import com.gekkotron.nidoo.feature.automations.presentation.RoutinesMessage
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.automations_chip_all
import com.gekkotron.nidoo.feature.automations.resources.automations_chip_unassigned
import com.gekkotron.nidoo.feature.automations.resources.automations_empty_body
import com.gekkotron.nidoo.feature.automations.resources.automations_empty_title
import com.gekkotron.nidoo.feature.automations.resources.automations_loading
import com.gekkotron.nidoo.feature.automations.resources.automations_offline_banner
import com.gekkotron.nidoo.feature.automations.resources.automations_title
import com.gekkotron.nidoo.feature.automations.resources.automations_toggle_failed
import com.gekkotron.nidoo.feature.automations.resources.labels_edit_action
import com.gekkotron.nidoo.feature.automations.resources.labels_filter_all
import com.gekkotron.nidoo.feature.automations.resources.labels_needs_two
import com.gekkotron.nidoo.feature.automations.resources.labels_save_failed
import com.gekkotron.nidoo.designsystem.icons.RoomIcon
import com.gekkotron.nidoo.feature.automations.presentation.RoomMenu
import com.gekkotron.nidoo.feature.automations.presentation.RoomOption
import com.gekkotron.nidoo.feature.automations.resources.rooms_hub_outdated
import com.gekkotron.nidoo.feature.automations.resources.rooms_move_action
import com.gekkotron.nidoo.feature.automations.resources.rooms_none
import com.gekkotron.nidoo.feature.automations.resources.wake_up_empty_body
import com.gekkotron.nidoo.feature.automations.resources.wake_up_empty_title
import com.gekkotron.nidoo.feature.automations.resources.wake_up_name_required
import com.gekkotron.nidoo.feature.automations.resources.wake_up_pick_a_day
import com.gekkotron.nidoo.feature.automations.resources.wake_up_save_failed
import com.gekkotron.nidoo.feature.automations.resources.wake_up_unreadable
import com.gekkotron.nidoo.flows.LabelAction
import com.gekkotron.nidoo.flows.SkippedFlow
import com.gekkotron.nidoo.flows.WakeUpTime
import java.io.File
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h914dp-xxhdpi")
class AutomationsScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val selected = mutableListOf<String>()
    private val toggled = mutableListOf<Pair<String, Boolean>>()
    private var toastShown = 0
    private val sections = mutableListOf<RoutineSection>()
    private val tapped = mutableListOf<String>()
    private val dayToggles = mutableListOf<Int>()
    private val names = mutableListOf<String>()
    private var saves = 0

    private val chips = listOf(AutomationChip.All, AutomationChip.Room("living", "Living room"), AutomationChip.Unassigned)

    private val rows = listOf(
        AutomationRow("a", "Evening lights", AreaLabel.Named("Living room"), enabled = true, toggleEnabled = true),
        AutomationRow("b", "Close shutters", AreaLabel.Unassigned, enabled = false, toggleEnabled = true),
        AutomationRow("c", "Vacation mode", null, enabled = false, toggleEnabled = true),
    )

    private fun state(
        isLoading: Boolean = false,
        isOffline: Boolean = false,
        rows: List<AutomationRow> = this.rows,
        toast: RoutinesMessage? = null,
        section: RoutineSection = RoutineSection.Flows,
        alarms: List<AlarmRow> = emptyList(),
        editor: AlarmEditor? = null,
    ) = AutomationsUiState(isLoading, isOffline, chips, ALL_KEY, rows, toast, section, alarms, editor)

    private val labelSelections = mutableListOf<String?>()
    private val picks = mutableListOf<String>()
    private val turnedAll = mutableListOf<Pair<String, Boolean>>()
    private val labelEdits = mutableListOf<String>()
    private val labelToggles = mutableListOf<String>()
    private var labelSaves = 0
    private val roomMenus = mutableListOf<String>()
    private val roomPicks = mutableListOf<String?>()
    private var roomMenuLabels = 0

    private val winter = LabelUi("winter", "Winter", "blue")
    private val summer = LabelUi("summer", "Summer", "amber")
    private val holidays = LabelUi("holidays", "Holidays", "green")

    private val labelledRows = listOf(
        AutomationRow("a", "Morning heating", AreaLabel.Named("Living room"), true, true, listOf(winter), canEditLabels = true, canMove = true),
        AutomationRow("b", "Afternoon cooling", AreaLabel.Named("Living room"), false, true, listOf(summer, holidays), canEditLabels = true, canMove = true),
    )

    private fun labelledState(
        selectedLabel: String? = "summer",
        labelSwitch: LabelSwitchUi? = LabelSwitchUi.Choice("Season", listOf(winter, summer), "winter", canPick = true, enabled = true),
        labelEditor: LabelEditor? = null,
        toast: RoutinesMessage? = null,
    ) = state(rows = labelledRows, toast = toast).copy(
        labelChips = listOf(winter, summer, holidays),
        selectedLabel = selectedLabel,
        labelSwitch = labelSwitch,
        labelEditor = labelEditor,
    )

    private fun show(state: AutomationsUiState, dark: Boolean = true) = compose.setContent {
        NidooTheme(if (dark) ThemeChoice.NIGHT_GLASS else ThemeChoice.IVOIRE) {
            NidooBackground {
                AutomationsScreen(
                    state,
                    onChipSelected = { selected += it },
                    onToggle = { id, on -> toggled += id to on },
                    onToastShown = { toastShown++ },
                    onSectionSelected = { sections += it },
                    onAlarmTapped = { tapped += it },
                    onEditorTime = { _, _ -> },
                    onEditorDayToggled = { dayToggles += it },
                    onEditorName = { names += it },
                    onEditorDismissed = {},
                    onEditorSave = { saves++ },
                    onLabelSelected = { labelSelections += it },
                    onLabelPicked = { picks += it },
                    onLabelTurnedAll = { id, on -> turnedAll += id to on },
                    onEditLabels = { labelEdits += it },
                    onLabelEditorToggled = { labelToggles += it },
                    onLabelEditorDismissed = {},
                    onLabelEditorSave = { labelSaves++ },
                    onRoomMenu = { roomMenus += it },
                    onRoomPicked = { roomPicks += it },
                    onRoomMenuDismissed = {},
                    onRoomMenuEditLabels = { roomMenuLabels++ },
                )
            }
        }
    }

    private fun text(res: StringResource) = runBlocking { getString(res) }

    private val weekdays = WakeUpTime(7, 5, listOf(1, 2, 3, 4, 5))
    private val alarms = listOf(
        AlarmRow("w1", "Weekdays", weekdays, enabled = true, toggleEnabled = true),
        AlarmRow("w2", "Broken", null, enabled = false, toggleEnabled = true),
    )

    @Test
    fun `the section switch shows both sections and reports the choice`() {
        show(state())
        compose.onNodeWithTag("routines_section_flows").assertExists()
        compose.onNodeWithTag("routines_section_wake_up").performClick()
        assertEquals(listOf(RoutineSection.WakeUp), sections)
    }

    @Test
    fun `the wake-up section shows an alarm with its time and days`() {
        show(state(section = RoutineSection.WakeUp, alarms = alarms))
        compose.onNodeWithText("Weekdays").assertExists()
        compose.onNodeWithText("07:05 · Mon–Fri").assertExists()
        compose.onNodeWithText("Evening lights").assertDoesNotExist()
    }

    @Test
    fun `an alarm switch toggles and the row opens the editor`() {
        show(state(section = RoutineSection.WakeUp, alarms = alarms))
        compose.onNodeWithTag("alarm_switch_w1").performClick()
        assertEquals(listOf("w1" to false), toggled)
        compose.onNodeWithTag("alarm_row_w1").performClick()
        assertEquals(listOf("w1"), tapped)
    }

    @Test
    fun `an unreadable alarm says so`() {
        show(state(section = RoutineSection.WakeUp, alarms = alarms))
        compose.onNodeWithText(text(Res.string.wake_up_unreadable)).assertExists()
    }

    @Test
    fun `no alarms shows the empty copy`() {
        show(state(section = RoutineSection.WakeUp))
        compose.onNodeWithText(text(Res.string.wake_up_empty_title)).assertExists()
        compose.onNodeWithText(text(Res.string.wake_up_empty_body)).assertExists()
    }

    @Test
    fun `the editor sheet shows the days and reports a toggle`() {
        val editor = AlarmEditor("w1", "Weekdays", 7, 5, setOf(1, 2, 3, 4, 5))
        show(state(section = RoutineSection.WakeUp, alarms = alarms, editor = editor))
        compose.onNodeWithTag("alarm_editor").assertExists()
        for (d in 1..5) compose.onNodeWithTag("alarm_day_$d").assertIsSelected()
        compose.onNodeWithTag("alarm_day_0").assertIsNotSelected()
        compose.onNodeWithTag("alarm_day_6").performClick()
        assertEquals(listOf(6), dayToggles)
        compose.onNodeWithTag("alarm_save").assertIsEnabled().performClick()
        assertEquals(1, saves)
    }

    @Test
    fun `the editor sheet shows the name in a field and reports an edit`() {
        val editor = AlarmEditor("w1", "Weekdays", 7, 5, setOf(1, 2, 3, 4, 5))
        show(state(section = RoutineSection.WakeUp, alarms = alarms, editor = editor))
        compose.onNodeWithTag("alarm_name").assertTextContains("Weekdays").performTextReplacement("Gym")
        assertEquals(listOf("Gym"), names)
    }

    @Test
    fun `typing keeps every keystroke while the editor state lags behind`() {
        // The editor below never updates, like a VM state that has not caught up yet.
        val editor = AlarmEditor("w1", "", 7, 5, setOf(1), originalName = "Weekdays")
        show(state(section = RoutineSection.WakeUp, alarms = alarms, editor = editor))
        val field = compose.onNodeWithTag("alarm_name")
        field.performTextInput("Gym")
        field.performTextInput(" days")
        field.assertTextContains("Gym days")
        assertEquals(listOf("Gym", "Gym days"), names)
    }

    @Test
    fun `a blank name disables save and says why`() {
        val editor = AlarmEditor("w1", "", 7, 5, setOf(1), originalName = "Weekdays")
        show(state(section = RoutineSection.WakeUp, alarms = alarms, editor = editor))
        compose.onNodeWithTag("alarm_save").assertIsNotEnabled()
        compose.onNodeWithText(text(Res.string.wake_up_name_required)).assertExists()
    }

    @Test
    fun `save is disabled with no day and an error is shown`() {
        val editor = AlarmEditor("w1", "Weekdays", 7, 5, emptySet(), error = Res.string.wake_up_save_failed)
        show(state(section = RoutineSection.WakeUp, alarms = alarms, editor = editor))
        compose.onNodeWithTag("alarm_save").assertIsNotEnabled()
        compose.onNodeWithText(text(Res.string.wake_up_pick_a_day)).assertExists()
        compose.onNodeWithText(text(Res.string.wake_up_save_failed)).assertExists()
    }

    @Test
    fun `placeholders while loading and no empty copy`() {
        show(state(isLoading = true, rows = emptyList()))
        // The placeholder block is one merged node announced as "loading", so its tiles only show in the unmerged tree.
        assertTrue(compose.onAllNodesWithTag("automations-placeholder", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithContentDescription(text(Res.string.automations_loading)).assertExists()
        compose.onNodeWithText(text(Res.string.automations_empty_title)).assertDoesNotExist()
    }

    @Test
    fun `empty copy when settled with no rows`() {
        show(state(rows = emptyList()))
        compose.onNodeWithText(text(Res.string.automations_empty_title)).assertExists()
        compose.onNodeWithText(text(Res.string.automations_empty_body)).assertExists()
        assertTrue(compose.onAllNodesWithTag("automations-placeholder").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `offline with no rows shows the banner but no empty copy`() {
        show(state(isOffline = true, rows = emptyList()))
        compose.onNodeWithText(text(Res.string.automations_offline_banner)).assertExists()
        compose.onNodeWithText(text(Res.string.automations_empty_title)).assertDoesNotExist()
        compose.onNodeWithText(text(Res.string.automations_empty_body)).assertDoesNotExist()
    }

    @Test
    fun `renders title, chips and rows with area labels`() {
        show(state())
        compose.onNodeWithText(text(Res.string.automations_title)).assertExists()
        compose.onNodeWithText(text(Res.string.automations_chip_all)).assertExists()
        compose.onNodeWithText("Evening lights").assertExists()
        compose.onNodeWithText("Close shutters").assertExists()
        compose.onNodeWithText("Vacation mode").assertExists()
        // "Living room" shows as both a chip and the first row's area; Unassigned as a chip and the second row's area.
        assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasText("Living room")).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasText(text(Res.string.automations_chip_unassigned))).fetchSemanticsNodes().size)
        compose.onNodeWithText(text(Res.string.automations_empty_title)).assertDoesNotExist()
    }

    @Test
    fun `selecting a chip reports its key`() {
        show(state())
        compose.onNodeWithText(text(Res.string.automations_chip_all)).performClick()
        compose.onAllNodes(androidx.compose.ui.test.hasText("Living room") and androidx.compose.ui.test.hasClickAction())[0].performClick()
        assertEquals(listOf(ALL_KEY, "living"), selected)
    }

    @Test
    fun `offline banner shows and switches are disabled`() {
        show(state(isOffline = true, rows = rows.map { it.copy(toggleEnabled = false) }))
        compose.onNodeWithText(text(Res.string.automations_offline_banner)).assertExists()
        for (i in rows.indices) compose.onAllNodes(isToggleable())[i].assertIsNotEnabled()
    }

    @Test
    fun `online has no banner and enabled switches`() {
        show(state())
        compose.onNodeWithText(text(Res.string.automations_offline_banner)).assertDoesNotExist()
        compose.onAllNodes(isToggleable())[0].assertIsEnabled()
    }

    @Test
    fun `row switch is named by the flow name`() {
        show(state())
        compose.onNode(isToggleable() and androidx.compose.ui.test.hasText("Evening lights")).assertExists()
    }

    @Test
    fun `clicking a switch requests the opposite state`() {
        show(state())
        compose.onAllNodes(isToggleable())[0].performClick()
        compose.onAllNodes(isToggleable())[1].performClick()
        assertEquals(listOf("a" to false, "b" to true), toggled)
    }

    @Test
    fun `toast is shown once then acknowledged`() {
        show(state(toast = RoutinesMessage.Text(Res.string.automations_toggle_failed)))
        compose.waitForIdle()
        compose.onNodeWithText(text(Res.string.automations_toggle_failed)).assertExists()
        assertEquals(1, toastShown)
    }

    /** Renders [state] and writes it to `build/screenshots/<name>.png`; fails on a blank render. */
    private fun screenshot(name: String, state: AutomationsUiState, dark: Boolean) {
        show(state, dark = dark)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(300)
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screenshots/$name.png").also { it.parentFile!!.mkdirs() }
            .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val seen = HashSet<Int>()
        for (x in 0 until bitmap.width step 7) for (y in 0 until bitmap.height step 7) seen += bitmap.getPixel(x, y)
        assertTrue(seen.size > 1, "blank render")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h914dp-xxhdpi")
    fun `screenshot loaded light`() = screenshot("automations-loaded-light", state(), dark = false)

    @Test
    @Config(qualifiers = "en-w411dp-h914dp-xxhdpi")
    fun `screenshot labels light`() = screenshot("automations-labels-light", labelledState(), dark = false)

    @Test
    @Config(qualifiers = "fr-w411dp-h914dp-xxhdpi")
    fun `screenshot labels dark`() = screenshot("automations-labels-dark-fr", labelledState(), dark = true)

    @Test
    fun `rows show their labels and the filter lists every label`() {
        show(labelledState(selectedLabel = null, labelSwitch = null))
        compose.onNodeWithTag("label_pill_winter", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("label_pill_holidays", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("label_filter").assertExists()
        compose.onNodeWithText(text(Res.string.labels_filter_all)).assertIsSelected()
        compose.onNode(hasText("Holidays") and hasAnyAncestor(hasTestTag("label_filter"))).performClick()
        compose.onNodeWithTag("label_switch").assertDoesNotExist()
        assertEquals(listOf<String?>("holidays"), labelSelections)
    }

    @Test
    fun `a hub without labels shows no label filter`() {
        show(state())
        compose.onNodeWithTag("label_filter").assertDoesNotExist()
        compose.onNodeWithTag("label_switch").assertDoesNotExist()
    }

    @Test
    fun `the choice switch picks a label and the all labels chip clears the filter`() {
        show(labelledState())
        compose.onNodeWithTag("label_pick_winter").assertIsSelected()
        compose.onNodeWithTag("label_pick_summer").assertIsNotSelected().performClick()
        assertEquals(listOf("summer"), picks)
        compose.onNodeWithText(text(Res.string.labels_filter_all)).performClick()
        assertEquals(listOf<String?>(null), labelSelections)
    }

    @Test
    fun `a disabled switch cannot be pressed and a lonely choice needs two labels`() {
        show(labelledState(labelSwitch = LabelSwitchUi.Choice("Season", listOf(winter, summer), null, canPick = true, enabled = false)))
        compose.onNodeWithTag("label_pick_summer").assertIsNotEnabled()
        compose.onNodeWithTag("label_pick_summer").performClick()
        assertTrue(picks.isEmpty())
    }

    @Test
    fun `a choice of one label says it needs two`() {
        show(labelledState(labelSwitch = LabelSwitchUi.Choice("Season", listOf(winter), null, canPick = false, enabled = true)))
        compose.onNodeWithText(text(Res.string.labels_needs_two)).assertExists()
        compose.onNodeWithTag("label_pick_winter").assertDoesNotExist()
    }

    @Test
    fun `a standalone label turns all its flows on or off`() {
        show(labelledState(selectedLabel = "holidays", labelSwitch = LabelSwitchUi.Standalone(holidays, enabled = true)))
        compose.onNodeWithTag("label_all_on").performClick()
        compose.onNodeWithTag("label_all_off").performClick()
        assertEquals(listOf("holidays" to true, "holidays" to false), turnedAll)
    }

    private fun hasCustomAction(label: String) = SemanticsMatcher("has the $label action") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == label }
    }

    @Test
    fun `a long press on a row opens its room menu and a tap still toggles it`() {
        show(labelledState(selectedLabel = null, labelSwitch = null))
        compose.onNodeWithTag("automation_row_b").performTouchInput { longClick() }
        assertEquals(listOf("b"), roomMenus)
        compose.onNodeWithTag("automation_row_b").performClick()
        assertEquals(listOf("b" to true), toggled)
        compose.onNodeWithTag("automation_row_a")
            .assert(hasCustomAction(text(Res.string.rooms_move_action)))
            .assert(hasCustomAction(text(Res.string.labels_edit_action)))
    }

    @Test
    fun `a row that cannot move has no long press and no actions`() {
        show(state())
        compose.onNodeWithTag("automation_row_a").performTouchInput { longClick() }
        assertTrue(roomMenus.isEmpty())
        compose.onNodeWithTag("automation_row_a").assert(hasCustomAction(text(Res.string.rooms_move_action)).not())
    }

    private val rooms = listOf(RoomOption("living", "Living room", RoomIcon.LIVING_ROOM), RoomOption("kitchen", "Kitchen", RoomIcon.KITCHEN))

    @Test
    fun `the room menu checks the flow's room and a tap moves it`() {
        show(labelledState(selectedLabel = null, labelSwitch = null).copy(roomMenu = RoomMenu("b", "Afternoon cooling", rooms, "living", canEditLabels = true)))
        compose.onNodeWithTag("room_menu").assertExists()
        compose.onNodeWithTag("room_option_living").assertIsSelected()
        compose.onNodeWithTag("room_option_kitchen").assertIsNotSelected().performClick()
        compose.onNodeWithText(text(Res.string.rooms_none)).assertExists()
        compose.onNodeWithTag("room_option_none").assertIsNotSelected().performClick()
        compose.onNodeWithTag("room_menu_labels").performClick()
        assertEquals(listOf("kitchen", null), roomPicks)
        assertEquals(1, roomMenuLabels)
    }

    @Test
    fun `a flow in no room has no room checked and a hub without labels no labels entry`() {
        show(state().copy(roomMenu = RoomMenu("a", "Evening lights", rooms, null, canEditLabels = false)))
        compose.onNodeWithTag("room_option_none").assertIsSelected()
        compose.onNodeWithTag("room_menu_labels").assertDoesNotExist()
    }

    @Test
    fun `while moving the rooms are disabled and a refusal shows its reason`() {
        show(state().copy(roomMenu = RoomMenu("a", "Evening lights", rooms, null, canEditLabels = false, saving = true, error = Res.string.rooms_hub_outdated)))
        compose.onNodeWithTag("room_option_kitchen").assertIsNotEnabled()
        compose.onNodeWithTag("room_option_none").assertIsNotEnabled()
        compose.onNodeWithText(text(Res.string.rooms_hub_outdated)).assertExists()
    }

    @Test
    fun `the labels sheet toggles a label and saves`() {
        show(labelledState(labelEditor = LabelEditor("b", "Afternoon cooling", listOf(winter, summer, holidays), setOf("summer"))))
        compose.onNodeWithTag("label_editor").assertExists()
        compose.onNodeWithTag("label_option_summer").assertIsSelected()
        compose.onNodeWithTag("label_option_winter").assertIsNotSelected().performClick()
        compose.onNodeWithTag("label_save").performClick()
        assertEquals(listOf("winter"), labelToggles)
        assertEquals(1, labelSaves)
    }

    @Test
    fun `the labels sheet shows its error`() {
        show(labelledState(labelEditor = LabelEditor("b", "Afternoon cooling", listOf(winter), emptySet(), error = Res.string.labels_save_failed)))
        compose.onNodeWithText(text(Res.string.labels_save_failed)).assertExists()
    }

    @Test
    fun `a switch result reads like the web UI`() {
        val skipped = listOf(SkippedFlow("old", "Old heater", "invalid"))
        show(labelledState(toast = RoutinesMessage.LabelSwitched("Summer", LabelAction.Pick, 1, 2, skipped)))
        compose.onNodeWithText("Summer picked: 1 on, 2 off. 1 not changed: Old heater (invalid).").assertExists()
    }

    @Test
    fun `turning a label on with nothing to change says so`() {
        show(labelledState(toast = RoutinesMessage.LabelSwitched("Holidays", LabelAction.On, 0, 0, emptyList())))
        compose.onNodeWithText("Holidays: nothing to change.").assertExists()
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h914dp-xxhdpi")
    fun `a switch result in French takes the plural for every count but one`() {
        val skipped = listOf(SkippedFlow("a", "A", "invalid"), SkippedFlow("b", "B", "publish: broker offline"))
        show(labelledState(toast = RoutinesMessage.LabelSwitched("Été", LabelAction.Pick, 1, 0, skipped)))
        compose.onNodeWithText("Été choisi\u00a0: 1 activée, 0 désactivées. 2 non modifiées\u00a0: A (invalide), B (publish: broker offline).").assertExists()
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h914dp-xxhdpi")
    fun `turning a label off in French`() {
        show(labelledState(toast = RoutinesMessage.LabelSwitched("Vacances", LabelAction.Off, 0, 1, emptyList())))
        compose.onNodeWithText("Vacances\u00a0: 1 désactivée.").assertExists()
    }

    /** The loading placeholders drawn now and again 450 ms later (half a pulse), with the clock frozen. */
    private fun placeholderFrames(animatorScale: Float): Pair<IntArray, IntArray> {
        Settings.Global.putFloat(compose.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, animatorScale)
        compose.mainClock.autoAdvance = false
        show(state(isLoading = true, rows = emptyList()))
        compose.mainClock.advanceTimeBy(100)
        fun frame(): IntArray {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        }
        val first = frame()
        compose.mainClock.advanceTimeBy(450)
        return first to frame()
    }

    @Test
    fun `the loading placeholders pulse`() {
        val (a, b) = placeholderFrames(animatorScale = 1f)
        assertFalse(a.contentEquals(b), "the placeholders did not pulse: this test could not see motion")
    }

    @Test
    fun `with animations off the loading placeholders are drawn still`() {
        val (a, b) = placeholderFrames(animatorScale = 0f)
        assertTrue(a.contentEquals(b), "the placeholders pulsed with animations off")
    }
}
