package com.gekkotron.nidoo.shared

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.db.AlertDatabase
import com.gekkotron.nidoo.alerts.demo.DemoAlerts
import com.gekkotron.nidoo.alerts.media.Media
import com.gekkotron.nidoo.alerts.media.MediaSource
import com.gekkotron.nidoo.alerts.media.VideoCache
import com.gekkotron.nidoo.alerts.reply.AlertReplies
import com.gekkotron.nidoo.alerts.reply.ReplyOutcome
import com.gekkotron.nidoo.alerts.sync.HistorySync
import com.gekkotron.nidoo.feature.alerts.di.alertsModule
import com.gekkotron.nidoo.feature.alerts.presentation.NoNotificationPermission
import com.gekkotron.nidoo.feature.alerts.presentation.NotificationPermission
import com.gekkotron.nidoo.climate.ClimateRepository
import com.gekkotron.nidoo.connection.ConnectionTester
import com.gekkotron.nidoo.connection.EntitySourceSession
import com.gekkotron.nidoo.dashboards.DashboardsRepository
import com.gekkotron.nidoo.data.AppPreferences
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileRepository
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.data.SecretStore
import com.gekkotron.nidoo.demo.DemoBroker
import com.gekkotron.nidoo.feature.energy.di.energyModule
import com.gekkotron.nidoo.feature.history.di.historyModule
import com.gekkotron.nidoo.shared.di.mainTabsModule
import com.gekkotron.nidoo.feature.home.di.homeModule
import com.gekkotron.nidoo.feature.home.presentation.HomeViewModel
import com.gekkotron.nidoo.feature.automations.di.automationsModule
import com.gekkotron.nidoo.feature.security.di.securityModule
import com.gekkotron.nidoo.feature.settings.di.settingsModule
import com.gekkotron.nidoo.assist.AssistClient
import com.gekkotron.nidoo.assist.AssistReply
import com.gekkotron.nidoo.assist.AssistResult
import com.gekkotron.nidoo.feature.settings.presentation.PlatformSettings
import com.gekkotron.nidoo.feature.settings.presentation.VoicePlatformSettings
import com.gekkotron.nidoo.feature.voice.AudioPlayer
import com.gekkotron.nidoo.feature.voice.SpeechAvailability
import com.gekkotron.nidoo.feature.voice.SpeechCapture
import com.gekkotron.nidoo.feature.voice.SpeechCaptureFactory
import com.gekkotron.nidoo.feature.voice.VoicePermissions
import com.gekkotron.nidoo.feature.voice.di.voiceModule
import com.gekkotron.nidoo.feature.onboarding.di.onboardingModule
import com.gekkotron.nidoo.flows.FlowsClient
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.history.HistoryClient
import com.gekkotron.nidoo.shared.di.sharedModule
import com.gekkotron.nidoo.source.EntitySource
import com.gekkotron.nidoo.transport.MqttTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The iOS shell, run on Robolectric: what the user sees across "Set up again". */
@RunWith(AndroidJUnit4::class)
class NidooAppTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve("nidoo-app-${Random.nextLong().toULong()}")
    /** The distinct sources handed out: Home's ViewModels each ask for one, so the same source is asked for many times. */
    private val sources: MutableSet<EntitySource> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))

    /** The alert history in memory; opened on first use and closed after each test. */
    private val alertDb = lazy {
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AlertDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        koinApp.close()
        if (alertDb.isInitialized()) alertDb.value.close()
        scope.cancel()
        FileSystem.SYSTEM.deleteRecursively(dir)
    }

    private object PlainSecrets : SecretStore {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(cipher: ByteArray) = cipher
    }

    /** No clip is ever downloaded in these tests. */
    private object NoMedia : MediaSource {
        override suspend fun bytes(url: String, maxBytes: Long, onProgress: (Long, Long?) -> Unit): Result<Media> =
            Result.failure(IllegalStateException("no media in tests"))
    }

    private object NoFlowsClient : FlowsClient {
        override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
    }

    /** What the iOS module provides: the demo house on the transport, fakes for the HTTP clients. */
    private val platform = module {
        single { ProfileRepository.create(dir.resolve(ProfileRepository.FILE), PlainSecrets, scope) }
        single { AppPreferences.create(dir.resolve(AppPreferences.FILE), scope) }
        single<MqttTransport> { DemoBroker(scope) }
        single { EntitySourceSession(get(), scope) }
        single<HistoryClient> { HistoryClient.None }
        single { DashboardsRepository(scope) }
        single { FlowsRepository(NoFlowsClient, scope) }
        single { ClimateRepository(scope) }
        factory<EntitySource> {
            get<EntitySourceSession>().current((get<ProfileRepository>().state.value as? ProfileState.Ready)?.profile).also { sources += it }
        }
        single { ConnectionTester { emptyFlow() } }
        single { SetUpAgainHook {} }
        single { NotificationStepHook {} }
        single<PlatformSettings> { VoicePlatformSettings(get(), SpeechAvailability.Status.Ready) }
        single<AssistClient> { NoAssist }
        single<AudioPlayer> { SilentPlayer }
        // The sheet only needs a capture to exist; these tests never hear anything.
        single<SpeechCaptureFactory> { SpeechCaptureFactory { IdleCapture } }
        single<VoicePermissions> { micPermission }
        // Alerts: the history in memory, no history topic, no clips; replies always go through.
        single { alertDb.value }
        single { AlertRepository(get<AlertDatabase>().alerts()) }
        single { HistorySync(emptyFlow(), get()) }
        single { VideoCache(dir.resolve("alerts/video"), NoMedia) }
        single<AlertReplies> { AlertReplies { _, _, _ -> ReplyOutcome.SENT } }
        single<NotificationPermission> { NoNotificationPermission }
    }

    /** What the fake permission answers; each test sets it before opening the sheet. */
    private var micGranted = true
    private var micAsks = 0
    private val micPermission = object : VoicePermissions {
        override suspend fun request(): Boolean {
            micAsks++
            return micGranted
        }
    }

    private object NoAssist : AssistClient {
        override suspend fun send(text: String): AssistResult = AssistResult.NoHub
        override suspend fun answer(reply: AssistReply): AssistResult = AssistResult.NoHub
        override suspend fun speech(text: String): ByteArray? = null
    }

    private object SilentPlayer : AudioPlayer {
        override suspend fun play(wav: ByteArray) = true
        override fun stop() = Unit
    }

    private object IdleCapture : SpeechCapture {
        override fun start(callbacks: SpeechCapture.Callbacks) = Unit
        override fun cancel() = Unit
    }

    /** Counts Home's ViewModels, built as `homeModule` builds them (Koin lets a later definition replace an earlier one). */
    private val homeCreations = AtomicInteger()
    private val countingHome = module {
        viewModel {
            homeCreations.incrementAndGet()
            HomeViewModel(
                source = get(),
                savedState = get(),
                defaultDispatcher = Dispatchers.Default,
                labels = get(),
                history = get(),
                preferences = get(),
                climate = get(),
                transport = get(),
            )
        }
    }

    private val koinApp by lazy { koinApplication { modules(platform, onboardingModule, sharedModule, homeModule, settingsModule, energyModule, historyModule, securityModule, automationsModule, mainTabsModule, voiceModule, alertsModule, countingHome) } }

    private fun showApp(platform: ShellPlatform = ShellPlatform()) {
        compose.setContent { KoinIsolatedContext(koinApp) { NidooApp(platform) } }
    }

    /** The graph's pending link, as a notification or widget tap would set it. */
    private val links: PendingLinks get() = koinApp.koin.get()

    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForDescription(label: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }

    /** Home's own controls: the settings button is on screen only there (the Rooms step and Settings have none). */
    private fun waitForHome() = waitForDescription("Settings")

    @Test
    fun setUpAgainAfterTheDemoShowsAWorkingWelcome() {
        showApp()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()
        setUpAgainFromSettings()

        compose.onNodeWithText("Scan setup code").assertIsEnabled()
        compose.onNodeWithText("Enter manually").assertIsEnabled()
        compose.onNodeWithText("Try the demo").assertIsEnabled()
    }

    @Test
    fun aNewHouseGetsANewSource() {
        showApp()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()
        setUpAgainFromSettings()
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()

        assertEquals(2, sources.size)
        // The rule behind it: a new house gets a new HomeViewModel, one per house.
        assertEquals(2, homeCreations.get())
    }

    @Test
    fun aNewProfileShowsTheRoomsStepThenHome() {
        showApp()
        waitFor("Try the demo")
        // A saved direct profile starts with the Rooms step; the demo broker stands in for its hub.
        val profiles = koinApp.koin.get<ProfileRepository>()
        runBlocking { profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local"))) }
        waitFor("Which room is each device in?")
        finishRoomsStep()
        waitForHome()
        // A demo device card, which only Home draws.
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Floor lamp", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Skip or Done on the Rooms step. */
    private fun finishRoomsStep() {
        // The button ends a long list, which a LazyColumn composes only once it is scrolled to.
        val finish = hasText("Skip") or hasText("Done")
        compose.waitUntil(5_000) { compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollAction()).performScrollToNode(finish)
        compose.onNode(finish).performClick()
    }

    /** A direct profile on the demo broker, as onboarding saves it: the Rooms step and the notification step are pending. */
    private fun saveDirectProfile(): ProfileRepository {
        val profiles = koinApp.koin.get<ProfileRepository>()
        runBlocking { profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local"))) }
        return profiles
    }

    @Test
    fun withoutANotificationStepHomeIsReached() {
        showApp()
        waitFor("Try the demo")
        val profiles = saveDirectProfile()
        runBlocking { profiles.finishRooms() }
        waitForHome()
        // The shell closes the step it has no screen for.
        compose.waitUntil(5_000) { (profiles.state.value as? ProfileState.Ready)?.notificationsPending == false }
    }

    @Test
    fun aPlatformStepShowsAfterRoomsAndItsDoneReachesHome() {
        showApp(ShellPlatform(notificationsStep = { done -> Button(done) { Text("Step done") } }))
        waitFor("Try the demo")
        val profiles = saveDirectProfile()
        waitFor("Which room is each device in?")
        finishRoomsStep()
        waitFor("Step done")
        assertTrue(compose.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Step done").performClick()
        waitForHome()
        compose.waitUntil(5_000) { (profiles.state.value as? ProfileState.Ready)?.notificationsPending == false }
    }

    @Test
    fun onHomeRootRunsOnlyOnceHomeIsTheRoot() {
        showApp(ShellPlatform(onHomeRoot = { Text("Home root effect") }))
        waitFor("Try the demo")
        compose.onNodeWithText("Home root effect").assertDoesNotExist()
        saveDirectProfile()
        waitFor("Which room is each device in?")
        compose.onNodeWithText("Home root effect").assertDoesNotExist()
        finishRoomsStep()
        waitForHome()
        waitFor("Home root effect")
    }

    @Test
    fun licencesShowOnlyWithAReport() {
        var platform by mutableStateOf(ShellPlatform())
        compose.setContent { KoinIsolatedContext(koinApp) { NidooApp(platform) } }
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()
        openAbout()
        compose.onNodeWithText("Open-source licences").assertDoesNotExist()
        systemBack()
        waitFor("Appearance")
        systemBack()
        waitForHome()

        platform = ShellPlatform(licencesJson = { "{\"libraries\":[],\"licenses\":{}}" })
        openAbout()
        compose.onNodeWithText("Open-source licences").performScrollTo().performClick()
        // The licences page: its title replaces the About page (and its notice), and its back action returns there.
        compose.waitUntil(5_000) { compose.onAllNodesWithText(ABOUT_NOTICE, substring = true).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Open-source licences").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(ABOUT_NOTICE, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Settings › About, with its notice. */
    private fun openAbout() {
        openSettings()
        compose.onNodeWithText("About").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(ABOUT_NOTICE, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aLinkWaitsForRoomsThenOpensOnHome() {
        showApp()
        waitFor("Try the demo")
        saveDirectProfile()
        waitFor("Which room is each device in?")
        links.open(AppLink.Settings())
        compose.waitForIdle()
        compose.onNodeWithText("Which room is each device in?").assertExists()
        assertEquals(AppLink.Settings(), links.link.value)
        finishRoomsStep()
        // Settings over Home: the list shows, and back returns to Home.
        waitFor("Appearance")
        assertNull(links.link.value)
        systemBack()
        waitForHome()
    }

    private val alertSheetTitle = hasText("Front door opened") and hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))

    /** The demo with its alerts stored, then the security alert's link, as a tapped notification opens it. */
    private fun demoWithALinkedAlert() {
        demoHome()
        storeDemoAlerts()
        links.open(AppLink.Alert("demo-security"))
        compose.waitUntil(5_000) { compose.onAllNodes(alertSheetTitle).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun anAlertLinkOpensTheSheetOnHome() {
        demoWithALinkedAlert()
        assertNull(links.link.value)
    }

    @Test
    fun backFromALinkedAlertReturnsToHome() {
        demoWithALinkedAlert()
        systemBack()
        waitForHome()
        compose.onNode(homeTab).assertExists()
        compose.onNode(alertSheetTitle).assertDoesNotExist()
    }

    @Test
    fun aLinkDuringOnboardingIsDropped() {
        showApp()
        waitFor("Try the demo")
        links.open(AppLink.Alert("a1"))
        compose.waitUntil(5_000) { links.link.value == null }
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()
        compose.waitForIdle()
        compose.onAllNodes(bottomSheet).assertCountEquals(0)
        assertNull(links.link.value)
    }

    /** Settings › Connection › "Set up connection again" › confirm. */
    private fun setUpAgainFromSettings() {
        openSettings()
        compose.onNodeWithText("Connection").performScrollTo().performClick()
        waitFor("Set up connection again")
        compose.onNodeWithText("Set up connection again").performScrollTo().performClick()
        waitFor("Set up again?")
        compose.onNodeWithText("Set up again").performClick()
        waitFor("Try the demo")
    }

    private fun demoHome() {
        showApp()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForHome()
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription("Settings").performClick()
        waitFor("Appearance")
    }

    private fun systemBack() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun settingsOpensTheRealSettings() {
        demoHome()
        openSettings()
        compose.onNodeWithText("Connection").assertExists()
        compose.onNodeWithText("Notifications").assertDoesNotExist()
    }

    @Test
    fun setUpAgainFromConnectionReturnsToWelcome() {
        demoHome()
        setUpAgainFromSettings()
        compose.onNodeWithText("Scan setup code").assertIsEnabled()
    }

    @Test
    fun backFromASettingsPageReturnsToTheList() {
        demoHome()
        openSettings()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        waitFor("Theme")
        systemBack()
        waitFor("Appearance")
        compose.onNodeWithText("Theme").assertDoesNotExist()
        systemBack()
        waitForHome()
    }

    @Test
    fun backOnHomeStaysOnHome() {
        demoHome()
        systemBack()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Settings").assertExists()
    }

    @Test
    fun roomOrderOpensFromSettings() {
        demoHome()
        openSettings()
        compose.onNodeWithText("Rooms").performClick()
        waitFor("Drag to change the order of the room chips on Home.")
    }

    @Test
    fun homeKeepsItsViewModelWhenTheProfileIsEdited() {
        showApp()
        waitFor("Try the demo")
        val profiles = koinApp.koin.get<ProfileRepository>()
        runBlocking {
            profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local")))
            profiles.finishRooms()
        }
        waitForHome()
        assertEquals(1, homeCreations.get())
        openSettings()
        runBlocking { profiles.setHistoryUrl("http://hub.lan:8090") }
        compose.waitForIdle()
        systemBack()
        waitForHome()
        assertEquals(1, homeCreations.get())
    }

    @Test
    fun routinesShowsForAHubAndLeavesWhenTheDemoTurnsOn() {
        showApp()
        waitFor("Try the demo")
        val profiles = koinApp.koin.get<ProfileRepository>()
        runBlocking {
            profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local")))
            profiles.finishRooms()
        }
        waitForHome()
        compose.onNodeWithText("Routines").assertExists()
        compose.onNodeWithText("Routines").performClick()
        waitFor("Flows")
        systemBack()
        waitForHome()
        compose.onNodeWithText("Routines").performClick()
        waitFor("Flows")
        // The demo keeps roomsPending false, so the root stays Home: only the demo-leave effect moves the user.
        runBlocking { profiles.save(ConnectionProfile.Demo) }
        waitForHome()
        compose.onAllNodesWithText("Routines").assertCountEquals(0)
    }

    @Test
    fun homeShowsTheTabBarAndOpensEnergy() {
        demoHome()
        compose.onNodeWithText("Home").assertExists()
        compose.onNodeWithText("Energy").assertExists()
        compose.onNodeWithText("Security").assertExists()
        compose.onNodeWithText("Energy").performClick()
        // Energy's own content (its empty state's button, or the live subtitle) shows, and Home's gear is gone.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Go to Home").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Live", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Home").performClick()
        waitForHome()
    }

    @Test
    fun routinesTabIsHiddenUnderTheDemo() {
        demoHome()
        compose.onNodeWithText("Security").assertExists()
        compose.onNodeWithText("Routines").assertDoesNotExist()
    }

    @Test
    fun securityTabOpensSecurity() {
        demoHome()
        compose.onNodeWithText("Security").performClick()
        // The tab label and the screen title both read "Security"; the Security screen has its own content and Home's gear is gone.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Security").fetchSemanticsNodes().size >= 2 }
        assertTrue(compose.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isEmpty())
        // Security's room chips include a "Home" chip, so pick the tab by its role.
        compose.onNode(hasText("Home") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        waitForHome()
    }

    @Test
    fun settingsHasNoTabBar() {
        demoHome()
        openSettings()
        compose.onNodeWithText("Energy").assertDoesNotExist()
    }

    private fun enableVoice() = runBlocking { koinApp.koin.get<AppPreferences>().setVoiceEnabled(true) }

    @Test
    fun micHiddenWhileVoiceIsOff() {
        demoHome()
        compose.onNodeWithContentDescription("Say a command").assertDoesNotExist()
    }

    @Test
    fun micOpensTheVoiceSheet() {
        showApp()
        enableVoice()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForDescription("Say a command")
        compose.onNodeWithContentDescription("Say a command").performClick()
        waitFor("Listening…")
    }

    @Test
    fun deniedPermissionShowsPermissionError() {
        micGranted = false
        showApp()
        enableVoice()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForDescription("Say a command")
        compose.onNodeWithContentDescription("Say a command").performClick()
        waitFor("Microphone permission needed")
    }

    @Test
    fun retryAfterRefusalAsksAgain() {
        micGranted = false
        showApp()
        enableVoice()
        waitFor("Try the demo")
        compose.onNodeWithText("Try the demo").performClick()
        waitForDescription("Say a command")
        compose.onNodeWithContentDescription("Say a command").performClick()
        waitFor("Microphone permission needed")
        micGranted = true
        compose.onNodeWithText("Try again").performClick()
        waitFor("Listening…")
        assertEquals(2, micAsks)
    }

    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    /** The demo's alerts, as `DemoAlertSeeder` stores them, then the Security tab. */
    private fun demoSecurityWithAlerts() {
        demoHome()
        storeDemoAlerts()
        compose.onNodeWithText("Security").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Security").fetchSemanticsNodes().size >= 2 }
        // The section ends Security's list, which a LazyColumn composes only once it is scrolled to; its rows come from
        // Room a moment later, so the scroll is retried until the row is there.
        compose.waitUntil(5_000) {
            compose.onAllNodes(securityList).fetchSemanticsNodes().isNotEmpty() &&
                runCatching { compose.onNode(securityList).performScrollToNode(hasTestTag("alert-demo-security")) }.isSuccess
        }
        waitForTag("alert-demo-security")
    }

    /** The demo's alerts, as `DemoAlertSeeder` stores them. */
    private fun storeDemoAlerts() {
        val repository = koinApp.koin.get<AlertRepository>()
        runBlocking { DemoAlerts.all(Clock.System.now()).forEach { repository.upsert(it) } }
    }

    /** Security's list scrolls vertically; its room chips scroll sideways. */
    private val securityList = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private val homeTab = hasText("Home") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Test
    fun securityShowsRecentAlertsAndSeeAllOpensAlerts() {
        demoSecurityWithAlerts()
        compose.onNode(securityList).performScrollToNode(hasText("See all"))
        compose.onNodeWithText("See all").performClick()
        waitFor("Alerts")
        waitForTag("alert-demo-camera")
        // The full list has no tab bar and no "Recent alerts" section.
        compose.onNode(homeTab).assertDoesNotExist()
        compose.onNodeWithText("Recent alerts").assertDoesNotExist()
        systemBack()
        // Back on Security: the tab bar is back with Security selected.
        val securityTab = hasText("Security") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and isSelected()
        compose.waitUntil(5_000) { compose.onAllNodes(securityTab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Alerts").assertDoesNotExist()
    }

    @Test
    fun aRowOpensTheDetailSheet() {
        demoSecurityWithAlerts()
        val title = hasText("Front door opened") and hasAnyAncestor(bottomSheet)
        val chip = hasText("Security") and hasAnyAncestor(bottomSheet)
        compose.onNode(title).assertDoesNotExist()
        compose.onNodeWithTag("alert-demo-security").performClick()
        // Inside the sheet: the alert's title and its channel chip.
        compose.waitUntil(5_000) { compose.onAllNodes(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(chip).assertExists()
    }

    private companion object {
        /** About's notice, which only the About page shows. */
        const val ABOUT_NOTICE = "Nidoo bundles the Inter and Manrope typefaces"
    }

    /** Material's modal bottom sheet names its pane; nothing else on these screens does. */
    private val bottomSheet = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)
}
