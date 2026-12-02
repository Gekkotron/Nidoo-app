package com.gekkotron.nidoo.shared

import com.gekkotron.nidoo.connection.EntitySourceSession
import com.gekkotron.nidoo.data.AppPreferences
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.GatewayConfig
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileRepository
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.data.RoutePreference
import com.gekkotron.nidoo.data.SecretStore
import com.gekkotron.nidoo.data.ThemePreference
import com.gekkotron.nidoo.designsystem.ThemeChoice
import com.gekkotron.nidoo.transport.Route
import com.gekkotron.nidoo.transport.testing.FakeMqttTransport
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {
    private val dir: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve("nidoo-shell-${Random.nextLong().toULong()}")
        .also { FileSystem.SYSTEM.createDirectories(it) }

    @AfterTest
    fun cleanUp() {
        Dispatchers.resetMain()
        FileSystem.SYSTEM.deleteRecursively(dir)
    }

    private object XorSecrets : SecretStore {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun decrypt(cipher: ByteArray) = encrypt(cipher)
    }

    private class Shell(
        val profiles: ProfileRepository,
        val preferences: AppPreferences,
        val session: EntitySourceSession,
        val links: PendingLinks,
        val vm: AppShellViewModel,
        val store: ViewModelStore,
    )

    /** How many times the notification step's hook ran (it runs on DataStore's IO thread). */
    private val stepRuns = MutableStateFlow(0)

    /** The profile state each cleanup saw; [failure] makes it throw after recording. */
    private class RecordingHook(var failure: Exception? = null) {
        val seen = mutableListOf<ProfileState>()
        lateinit var profiles: ProfileRepository
        val hook = SetUpAgainHook {
            seen += profiles.state.value
            failure?.let { throw it }
        }
    }

    private fun TestScope.shell(
        cleanup: RecordingHook = RecordingHook(),
        step: NotificationStepHook = NotificationStepHook { stepRuns.update { it + 1 } },
    ): Shell {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val profiles = ProfileRepository.create(dir.resolve(ProfileRepository.FILE), XorSecrets, backgroundScope)
        val preferences = AppPreferences.create(dir.resolve(AppPreferences.FILE), backgroundScope)
        val session = EntitySourceSession(FakeMqttTransport(), backgroundScope)
        cleanup.profiles = profiles
        val links = PendingLinks()
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { AppShellViewModel(profiles, preferences, session, cleanup.hook, links, step) } })[AppShellViewModel::class]
        return Shell(profiles, preferences, session, links, vm, store)
    }

    /**
     * Clears the ViewModel inside the test, before backgroundScope is cancelled and Main is reset: its launches on
     * DataStore's IO thread must not outlive the test and surface in the next one.
     */
    private fun shellTest(cleanup: RecordingHook = RecordingHook(), body: suspend TestScope.(Shell) -> Unit) = runTest {
        val s = shell(cleanup)
        try {
            body(s)
        } finally {
            s.store.clear()
        }
    }

    @Test
    fun setUpAgainForgetsTheProfileAndTheSource() = shellTest { s ->
        s.profiles.save(ConnectionProfile.Demo)
        s.profiles.state.first { it is ProfileState.Ready }
        s.session.current(ConnectionProfile.Demo)
        s.vm.setUpAgain()
        assertEquals(ProfileState.None, s.profiles.state.first { it !is ProfileState.Ready })
        // reset() follows clear(), which resumes from DataStore's IO thread: wait for it in real time.
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { while (s.session.peek() != null) delay(10) } }
        assertNull(s.session.peek())
    }

    @Test
    fun setUpAgainRunsTheCleanupBeforeForgetting() {
        val cleanup = RecordingHook()
        shellTest(cleanup) { s ->
            s.profiles.save(ConnectionProfile.Demo)
            s.profiles.state.first { it is ProfileState.Ready }
            s.vm.setUpAgain()
            runCurrent()
            assertEquals(ProfileState.None, s.profiles.state.first { it !is ProfileState.Ready })
            // The hook ran once, while the profile was still there.
            assertEquals(ConnectionProfile.Demo, assertIs<ProfileState.Ready>(cleanup.seen.single()).profile)
        }
    }

    @Test
    fun aFailingCleanupStillForgetsTheProfile() {
        val cleanup = RecordingHook(failure = IllegalStateException("database gone"))
        shellTest(cleanup) { s ->
            s.profiles.save(ConnectionProfile.Demo)
            s.profiles.state.first { it is ProfileState.Ready }
            s.session.current(ConnectionProfile.Demo)
            s.vm.setUpAgain()
            runCurrent()
            assertEquals(ProfileState.None, s.profiles.state.first { it !is ProfileState.Ready })
            assertEquals(ConnectionProfile.Demo, assertIs<ProfileState.Ready>(cleanup.seen.single()).profile)
            // reset() still runs after the failing hook: wait for it in real time.
            withContext(Dispatchers.Default) { withTimeout(5.seconds) { while (s.session.peek() != null) delay(10) } }
            assertNull(s.session.peek())
        }
    }

    @Test
    fun themeFollowsThePreference() = shellTest { s ->
        s.preferences.setTheme(ThemePreference.IVOIRE)
        assertEquals(ThemeChoice.IVOIRE, s.vm.theme.first { it == ThemeChoice.IVOIRE })
    }

    @Test
    fun finishNotificationsClearsTheStep() = shellTest { s ->
        s.profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local")))
        assertIs<ProfileState.Ready>(s.profiles.state.first { it is ProfileState.Ready && it.notificationsPending })
        s.vm.finishNotifications()
        assertFalse((s.profiles.state.first { it is ProfileState.Ready && !it.notificationsPending } as ProfileState.Ready).notificationsPending)
    }

    @Test
    fun finishNotificationsRunsTheStepHook() = shellTest { s ->
        s.profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local")))
        s.profiles.state.first { it is ProfileState.Ready && it.notificationsPending }
        s.vm.finishNotifications()
        s.profiles.state.first { it is ProfileState.Ready && !it.notificationsPending }
        // The hook runs in the finally after the write, which resumes from DataStore's IO thread: wait for it in real time.
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { stepRuns.first { it > 0 } } }
        assertEquals(1, stepRuns.value)
    }

    /** Push registration must not be lost because the shell went away while the hook ran (Android's old registrar call couldn't be cancelled). */
    @Test
    fun clearingTheShellWhileTheHookRunsStillFinishesIt() = runTest {
        // The hook holds at a gate the test opens after the clear, so it only counts if it runs outside the cancelled scope.
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val s = shell(step = NotificationStepHook {
            started.complete(Unit)
            gate.await()
            stepRuns.update { it + 1 }
        })
        s.profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local")))
        s.profiles.state.first { it is ProfileState.Ready && it.notificationsPending }
        s.vm.finishNotifications()
        // The write is done and the hook is running inside the finally: it resumes from DataStore's IO thread.
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { started.await() } }
        s.store.clear()
        gate.complete(Unit)
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { stepRuns.first { it > 0 } } }
        assertEquals(1, stepRuns.value)
    }

    @Test
    fun linkOpenedClearsOnlyThatLink() = shellTest { s ->
        val first = AppLink.Alert("a1")
        val second = AppLink.Settings()
        s.links.open(first)
        assertEquals(first, s.vm.pendingLink.value)
        s.links.open(second)
        // The host landed the first link after a newer one arrived: the newer one is kept.
        s.vm.linkOpened(first)
        assertEquals(second, s.vm.pendingLink.value)
        s.vm.linkOpened(second)
        assertNull(s.vm.pendingLink.value)
    }

    @Test
    fun setRouteSavesThePreference() = shellTest { s ->
        s.profiles.save(ConnectionProfile.Direct(LocalBroker("broker.local"), gateway = GatewayConfig("https://gw.example", ByteArray(GatewayConfig.KEY_BYTES), "broker.local")))
        s.profiles.state.first { it is ProfileState.Ready }
        s.vm.route.first { it != null }
        s.vm.setRoute(Route.GATEWAY)
        advanceUntilIdle()
        assertEquals(RoutePreference.GATEWAY, s.profiles.route.first { it == RoutePreference.GATEWAY })
    }
}
