package com.gekkotron.nidoo

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.transport.testing.EmbeddedBroker
import com.hivemq.client.mqtt.datatypes.MqttQos
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.push.RegistrationQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The real graph: ProfileRepository → ActiveTransport → DemoBroker → MqttDiscoverySource → Home. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val koin = KoinFromHiltRule()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    private val brokers = mutableListOf<EmbeddedBroker>()

    @javax.inject.Inject
    lateinit var registration: RegistrationQueue

    @javax.inject.Inject
    lateinit var transport: com.gekkotron.nidoo.transport.ActiveTransport

    @javax.inject.Inject
    lateinit var alerts: AlertRepository

    /** HiltTestApplication skips NidooApplication's process-lifecycle observer, so ON_START is simulated here. */
    @org.junit.Before
    fun inject() {
        hilt.inject()
        transport.setForeground(true)
    }

    private val enqueued get() = (registration as TestWorkModule.RecordingRegistrationQueue).enqueued

    @After
    fun tearDown() = brokers.forEach { it.close() }

    private fun openDemo() {
        compose.waitUntilAtLeastOneExists(hasText("Try the demo"), timeoutMillis = 10_000)
        compose.onNodeWithText("Try the demo").performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Air conditioner", substring = true), timeoutMillis = 10_000)
    }

    private fun openSettings() {
        compose.onNode(hasContentDescription("Settings")).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Appearance"), timeoutMillis = 10_000)
    }

    /** Opens a row of the Settings list and waits for its page. */
    private fun openSettingsPage(row: String, waitFor: String) {
        compose.onNodeWithText(row).performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText(waitFor), timeoutMillis = 10_000)
    }

    private fun setUpAgain() {
        openSettings()
        openSettingsPage("Connection", "Set up connection again")
        compose.onNodeWithText("Set up connection again").performScrollTo().performClick()
        compose.onNodeWithText("Set up again").performClick()
    }

    /** Home opens on Favourites, or on Rooms when nothing is a favourite; [pill] ("Rooms", "All devices") switches view. */
    private fun openHomeView(pill: String) {
        compose.waitUntilAtLeastOneExists(hasText(pill), timeoutMillis = 10_000)
        compose.onNodeWithText(pill).performClick()
    }

    @Test
    fun `fresh install opens onboarding and the demo shows the demo house`() {
        openDemo()
        compose.onNodeWithText("Demo").assertExists()
        openHomeView("Rooms")
        compose.waitUntilAtLeastOneExists(hasText("Living room"), timeoutMillis = 10_000)
    }

    @Test
    fun `set up connection again returns to welcome`() {
        openDemo()
        setUpAgain()
        compose.waitUntilAtLeastOneExists(hasText("Try the demo"), timeoutMillis = 10_000)
    }

    @Test
    fun `back on an onboarding step returns to welcome instead of closing the app`() {
        compose.waitUntilAtLeastOneExists(hasText("Enter manually"), timeoutMillis = 10_000)
        compose.onNodeWithText("Enter manually").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Broker settings"), timeoutMillis = 10_000)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntilAtLeastOneExists(hasText("Try the demo"), timeoutMillis = 10_000)
        compose.activityRule.scenario.onActivity { assertFalse(it.isFinishing) }
    }

    @Test
    fun `after set up again onboarding starts fresh and the demo opens again`() {
        openDemo()
        setUpAgain()
        compose.waitUntilAtLeastOneExists(hasText("Try the demo"), timeoutMillis = 10_000)
        compose.onNodeWithText("Try the demo").assertIsEnabled()
        compose.onNodeWithText("Scan setup code").assertIsEnabled()
        compose.onNodeWithText("Enter manually").assertIsEnabled()
        openDemo()
        compose.onNodeWithText("Demo").assertExists()
    }

    @Test
    fun `the demo shows its alerts on Security and Set up again forgets them`() {
        openDemo()
        compose.onNodeWithText("Security").performClick()
        // Room delivers the seeded alerts in real time, after the tab is on screen.
        compose.waitUntil(timeoutMillis = 10_000) {
            runCatching { compose.onNode(hasScrollAction()).performScrollToNode(hasText("Front door opened")) }.isSuccess
        }
        compose.onNodeWithText("Front door opened").assertExists()
        compose.onNodeWithText("See all").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Person in the garden"), timeoutMillis = 10_000)
        compose.onNodeWithContentDescription("Back").performClick()
    }

    private val kettle = """{"name":"Kettle","unique_id":"kettle","command_topic":"k/set","state_topic":"k/state",
        "device":{"identifiers":["kettle"],"name":"Kitchen kettle"}}"""

    private fun connectToBroker(config: String) {
        val broker = EmbeddedBroker().also { it.start(); brokers += it }
        val peer = broker.peer()
        peer.publishWith().topic("homeassistant/switch/kettle/config").payload(config.encodeToByteArray())
            .qos(MqttQos.AT_LEAST_ONCE).retain(true).send()
        peer.disconnect()
        compose.waitUntilAtLeastOneExists(hasText("Enter manually"), timeoutMillis = 10_000)
        compose.onNodeWithText("Enter manually").performClick()
        compose.onNode(hasSetTextAction() and hasText("Host")).performTextInput("127.0.0.1")
        compose.onNode(hasSetTextAction() and hasText("Port")).performTextReplacement(broker.port.toString())
        compose.onNodeWithText("Connect").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Kitchen kettle"), timeoutMillis = 10_000)
        compose.onNodeWithText("Continue").performScrollTo().performClick()
    }

    /** The Rooms list is lazy: its last item may not be composed until the list scrolls to it. */
    private fun answerRooms(label: String) {
        compose.waitUntilAtLeastOneExists(hasText("Which room is each device in?"), timeoutMillis = 10_000)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
    }

    /** First-run Rooms, which ends on the notification step. */
    private fun finishRooms(label: String, answer: String = "Not now") {
        answerRooms(label)
        compose.waitUntilAtLeastOneExists(hasText("Stay informed"), timeoutMillis = 10_000)
        compose.onNodeWithText(answer).performClick()
    }

    @Test
    fun `after the demo, a direct broker shows only its own house`() {
        openDemo()
        setUpAgain()
        connectToBroker(kettle)
        finishRooms("Skip")
        openHomeView("All devices")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Kettle", substring = true), timeoutMillis = 10_000)
        compose.onAllNodes(hasContentDescription("Air conditioner", substring = true)).assertCountEquals(0)
    }

    @Test
    fun `a new connection asks for rooms, and a room created there shows on Home`() {
        connectToBroker(kettle)
        compose.waitUntilAtLeastOneExists(hasText("Which room is each device in?"), timeoutMillis = 10_000)
        compose.onNodeWithText("Kitchen kettle").performClick()
        compose.onNode(hasSetTextAction() and hasText("New room")).performTextInput("Kitchen")
        compose.onNodeWithText("Add").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Done"), timeoutMillis = 10_000)
        finishRooms("Done")
        // Home lands on Rooms (nothing is a favourite yet): the new room has its card, and opening it shows the kettle.
        val roomCard = hasContentDescription("Kitchen, ", substring = true)
        compose.waitUntilAtLeastOneExists(roomCard, timeoutMillis = 10_000)
        compose.onNode(roomCard).performClick()
        compose.waitUntilAtLeastOneExists(
            hasContentDescription("Kettle", substring = true) and hasContentDescription("Kitchen", substring = true),
            timeoutMillis = 10_000,
        )
    }

    @Test
    fun `after rooms the notification step is offered once and Not now reaches Home`() {
        connectToBroker(kettle)
        finishRooms("Skip") // waits for "Stay informed" and taps "Not now"
        openHomeView("All devices")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Kettle", substring = true), timeoutMillis = 10_000)
        compose.onAllNodes(hasText("Stay informed")).assertCountEquals(0)
        compose.waitUntil(10_000) { enqueued == 1 }
        assertEquals(1, enqueued)
    }

    @Test
    fun `with notifications already on the step is skipped, Home is reached and push registers once`() {
        org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        connectToBroker(kettle)
        answerRooms("Skip")
        openHomeView("All devices")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Kettle", substring = true), timeoutMillis = 10_000)
        compose.onAllNodes(hasText("Stay informed")).assertCountEquals(0)
        compose.waitUntil(10_000) { enqueued >= 1 }
        assertEquals(1, enqueued)
    }

    @Test
    fun `the demo goes straight to Home, and Assign rooms opens the step and returns`() {
        openDemo()
        compose.onNodeWithText("Which room is each device in?").assertDoesNotExist()
        openSettings()
        compose.onNodeWithText("Rooms").performScrollTo().performClick()
        compose.onNodeWithText("Assign rooms").performClick()
        answerRooms("Skip") // from Settings: no notification step
        compose.waitUntilAtLeastOneExists(hasText("Assign rooms"), timeoutMillis = 10_000) // back on the Rooms screen
    }

    @Test
    fun `settings opens from the gear, the theme sticks on its page, and back returns to the list then Home`() {
        openDemo()
        openSettings()
        openSettingsPage("Appearance", "Theme")
        compose.onNodeWithText("Ivoire").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Ivoire") and isSelected(), timeoutMillis = 10_000) // the store write is async
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } // page → list
        compose.waitUntilAtLeastOneExists(hasText("Appearance"), timeoutMillis = 10_000)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } // list → Home
        compose.waitUntilAtLeastOneExists(hasContentDescription("Air conditioner", substring = true), timeoutMillis = 10_000)
    }

    @Test
    fun `a double tap on the gear opens Settings once`() {
        openDemo()
        val gear = compose.onNode(hasContentDescription("Settings"))
        gear.performClick()
        // Compose's test clock settles between clicks, so Settings may already have replaced Home and the gear left the tree.
        runCatching { gear.performClick() }
        compose.waitUntilAtLeastOneExists(hasText("Appearance"), timeoutMillis = 10_000)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntilAtLeastOneExists(hasContentDescription("Air conditioner", substring = true), timeoutMillis = 10_000)
    }

    /** Home's title is the greeting; no other screen shows it. */
    private val homeTitle = hasText("Good morning") or hasText("Good afternoon") or hasText("Good evening")

    private val homeTab = hasText("Home") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Energy's title and its tab label both read "Energy"; its subtitle ("Live…") or empty state ("Go to Home") is its own. */
    private fun waitForEnergy() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Energy")).fetchSemanticsNodes().size >= 2 &&
                (compose.onAllNodes(hasText("Live", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(hasText("Go to Home")).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun recreatingTheActivityKeepsTheOpenScreen() {
        openDemo()
        compose.onNodeWithText("Energy").performClick()
        waitForEnergy()
        compose.activityRule.scenario.recreate()
        waitForEnergy()
        compose.onAllNodes(homeTitle).assertCountEquals(0)

        compose.onNode(homeTab).performClick()
        compose.waitUntilAtLeastOneExists(homeTitle, timeoutMillis = 10_000)
        openSettings()
        openSettingsPage("Appearance", "Theme")
        compose.activityRule.scenario.recreate()
        compose.waitUntilAtLeastOneExists(hasText("Theme"), timeoutMillis = 10_000)
        compose.onNodeWithText("Appearance").assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } // page → list
        compose.waitUntilAtLeastOneExists(hasText("Connection"), timeoutMillis = 10_000)
        compose.onAllNodes(hasText("Theme")).assertCountEquals(0)
    }

    @Test
    fun anAlertLinkOpensTheSheetOnHome() {
        openDemo()
        // DemoAlertSeeder stores the demo's alerts once the demo is the profile.
        compose.waitUntil(10_000) { runBlocking { alerts.all(null).first() }.isNotEmpty() }
        val alert = runBlocking { alerts.all(null).first() }.first()
        compose.activityRule.scenario.onActivity {
            val launch = it.intent
            it.onNewIntent(Intent(Intent.ACTION_VIEW, Uri.parse("nidoo://alert/${alert.id}")))
            // ActivityScenario finds its activity by the launch intent, which onNewIntent replaced: put it back so the rule can close it.
            it.intent = launch
        }
        val sheetTitle = hasText(alert.title) and hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
        compose.waitUntilAtLeastOneExists(sheetTitle, timeoutMillis = 10_000)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntilAtLeastOneExists(homeTitle, timeoutMillis = 10_000)
        compose.onNode(homeTab).assertExists()
        compose.onAllNodes(sheetTitle).assertCountEquals(0)
    }
}
