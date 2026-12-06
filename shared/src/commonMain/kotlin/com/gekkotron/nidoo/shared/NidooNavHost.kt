package com.gekkotron.nidoo.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.feature.alerts.ui.AlertDetailRoute
import com.gekkotron.nidoo.feature.alerts.ui.AlertsRoute
import com.gekkotron.nidoo.feature.alerts.ui.DeviceSheet
import com.gekkotron.nidoo.feature.alerts.ui.RecentAlertsEffects
import com.gekkotron.nidoo.feature.alerts.ui.RecentAlertsRoute
import com.gekkotron.nidoo.feature.automations.ui.AutomationsRoute
import com.gekkotron.nidoo.feature.energy.ui.EnergyRoute
import com.gekkotron.nidoo.feature.history.HistoryTarget
import com.gekkotron.nidoo.feature.history.ui.HistoryRoute
import com.gekkotron.nidoo.feature.home.rooms.RoomsRoute
import com.gekkotron.nidoo.feature.home.ui.CustomizeEntitySheet
import com.gekkotron.nidoo.feature.home.ui.EntityControlSheet
import com.gekkotron.nidoo.feature.home.ui.HomeRoute
import com.gekkotron.nidoo.feature.onboarding.ui.OnboardingRoute
import com.gekkotron.nidoo.feature.security.ui.SecurityRoute
import com.gekkotron.nidoo.feature.settings.licences.LicencesRoute
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.feature.settings.rooms.RoomOrderRoute
import com.gekkotron.nidoo.feature.settings.ui.SettingsPageRoute
import com.gekkotron.nidoo.feature.settings.ui.SettingsRoute
import com.gekkotron.nidoo.shared.tabs.MainTab
import com.gekkotron.nidoo.shared.tabs.MainTabBar
import com.gekkotron.nidoo.shared.tabs.MainTabsViewModel
import com.gekkotron.nidoo.shared.tabs.mainTabsFor
import org.koin.compose.viewmodel.koinViewModel

/**
 * One back stack for the app's lifetime, saved with [shellSavedState] (Android restores it after process death). A new
 * root (onboarding finished, or "set up again") replaces the entries inside it, so NavDisplay pops the old ones and clears
 * their ViewModel stores. Disposing the whole NavDisplay instead (key(root)) never pops anything, and the stale ViewModels
 * come back the next time the same root is shown.
 */
@Composable
internal fun NidooNavHost(shell: AppShellViewModel, root: NavKey, profile: ProfileState, platform: ShellPlatform) {
    val route by shell.route.collectAsStateWithLifecycle()
    val pendingLink by shell.pendingLink.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(shellSavedState, root)
    LaunchedEffect(root) { resetToRoot(backStack, root) }
    // Declared after resetToRoot's effect, so a cold start has its Home stack before the link's screens are pushed on it.
    LaunchedEffect(pendingLink, root) {
        val link = pendingLink ?: return@LaunchedEffect
        when (linkAction(root, link)) {
            LinkAction.OPEN -> {
                linkDestinations(link).forEach { push(backStack, it) }
                shell.linkOpened(link)
            }
            LinkAction.DROP -> shell.linkOpened(link)
            LinkAction.WAIT, LinkAction.NONE -> Unit
        }
    }
    if (root == HomeKey && profile is ProfileState.Ready) platform.onHomeRoot(profile)
    var voiceOpen by remember { mutableStateOf(false) }
    val top = backStack.lastOrNull()
    val tabs = mainTabsFor(profile)
    // The demo has no hub: leave Routines if the demo is switched on while it is open.
    val showAutomations = MainTab.AUTOMATIONS in tabs
    LaunchedEffect(showAutomations, top) { if (!showAutomations && top == AutomationsKey) selectTab(backStack, MainTab.HOME) }
    val openHistory: (HistoryTarget) -> Unit = { push(backStack, HistoryKey(it.encode())) }
    val openConnectionSettings = { linkDestinations(AppLink.Settings(SettingsPage.CONNECTION)).forEach { push(backStack, it) } }
    // An alert's "Open device": Home's control sheet. Its history link closes the alert first (leave): a sheet left open
    // shows over History during a back swipe and swallows it.
    val deviceSheet: DeviceSheet = { id, dismiss, leave, saveFailed ->
        EntityControlSheet(
            id, dismiss, onSaveFailed = saveFailed,
            onOpenHistory = {
                leave()
                openHistory(HistoryTarget.Entity(it))
            },
        )
    }
    val openVoice = platform.openVoice ?: { voiceOpen = true }
    // The bar owns the bottom inset on the main tabs; their own Scaffolds then only pad top and sides.
    val tabInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (showsTabBar(top)) {
                    val tabsVm = koinViewModel<MainTabsViewModel>()
                    val status by tabsVm.status.collectAsStateWithLifecycle()
                    MainTabBar(tabs, top?.mainTab(), { selectTab(backStack, it) }, status)
                }
            },
        ) { padding ->
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
                onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    entry<OnboardingKey> { OnboardingRoute() }
                    entry<RoomsKey> {
                        RoomsRoute(onDone = {
                            // First run: finishing flips the root, which replaces this entry. From Settings: pop back.
                            shell.finishRooms()
                            pop(backStack, RoomsKey)
                        })
                    }
                    // The root is NotificationsKey only when the platform has a step (rootFor).
                    // Null at the root is a no-op here: NidooApp closes the step it has no screen for (finishNotifications).
                    entry<NotificationsKey> {
                        val step = platform.notificationsStep
                        if (step == null) LaunchedEffect(Unit) { pop(backStack, NotificationsKey) } else step(shell::finishNotifications)
                    }
                    entry<HomeKey> {
                        // The mic shows only while Voice is on.
                        HomeRoute(
                            onOpenSettings = { push(backStack, SettingsKey) },
                            onOpenConnectionSettings = openConnectionSettings,
                            route = route,
                            onRouteChange = shell::setRoute,
                            windowInsets = tabInsets,
                            onOpenHistory = { openHistory(HistoryTarget.Entity(it)) },
                            onOpenEnergy = { selectTab(backStack, MainTab.ENERGY) },
                            onOpenVoice = openVoice,
                        )
                    }
                    entry<EnergyKey> {
                        EnergyRoute(
                            onOpenHome = { selectTab(backStack, MainTab.HOME) },
                            windowInsets = tabInsets,
                            onOpenHistory = { id -> openHistory(id?.let(HistoryTarget::Entity) ?: HistoryTarget.House) },
                            onOpenConnectionSettings = openConnectionSettings,
                            route = route,
                            onRouteChange = shell::setRoute,
                        )
                    }
                    entry<SecurityKey> {
                        SecurityRoute(
                            windowInsets = tabInsets,
                            customizeSheet = { id, onDismiss, onSaveFailed -> CustomizeEntitySheet(id, onDismiss, onSaveFailed) },
                            alertsSection = { RecentAlertsRoute(onOpenAll = { push(backStack, AlertsKey) }, deviceSheet = deviceSheet) },
                            alertsEffects = { RecentAlertsEffects(it) },
                            onOpenHistory = { openHistory(HistoryTarget.Entity(it)) },
                            onOpenConnectionSettings = openConnectionSettings,
                            route = route,
                            onRouteChange = shell::setRoute,
                        )
                    }
                    entry<AutomationsKey> { AutomationsRoute(windowInsets = tabInsets) }
                    entry<AlertsKey> {
                        AlertsRoute(onBack = { pop(backStack, AlertsKey) }, windowInsets = ScaffoldDefaults.contentWindowInsets, deviceSheet = deviceSheet)
                    }
                    // Opened by a link (`nidoo://alert/<id>`); only the sheet shows, over the app background.
                    entry<AlertDetailKey> { key -> AlertDetailRoute(key.id, onDismiss = { pop(backStack, key) }, deviceSheet = deviceSheet) }
                    entry<HistoryKey> { key ->
                        val target = HistoryTarget.decode(key.target)
                        if (target == null) LaunchedEffect(key) { pop(backStack, key) }
                        else HistoryRoute(target, onBack = { pop(backStack, key) }, windowInsets = ScaffoldDefaults.contentWindowInsets)
                    }
                    entry<SettingsKey> {
                        SettingsRoute(
                            onOpenPage = { push(backStack, SettingsPageKey(it)) },
                            onOpenRooms = { push(backStack, RoomOrderKey) },
                            onBack = { pop(backStack, SettingsKey) },
                        )
                    }
                    entry<SettingsPageKey> { key ->
                        SettingsPageRoute(
                            page = key.page,
                            route = route,
                            onRouteChange = shell::setRoute,
                            onSetUpAgain = shell::setUpAgain,
                            onOpenLicences = platform.licencesJson?.let { { push(backStack, LicencesKey) } },
                            platformPage = platform.settingsPage,
                            onBack = { pop(backStack, key) },
                        )
                    }
                    entry<RoomOrderKey> {
                        RoomOrderRoute(onAssignRooms = { push(backStack, RoomsKey) }, onBack = { pop(backStack, RoomOrderKey) })
                    }
                    // Reached only through About's row, which shows only with a report (licencesJson).
                    entry<LicencesKey> {
                        val licences = platform.licencesJson
                        if (licences == null) LaunchedEffect(Unit) { pop(backStack, LicencesKey) }
                        else LicencesRoute(licences, onBack = { pop(backStack, LicencesKey) })
                    }
                },
            )
        }
        if (voiceOpen) {
            val close = { voiceOpen = false }
            VoiceOverlay(
                onClose = close,
                onOpenSettings = {
                    close()
                    push(backStack, SettingsKey)
                    push(backStack, SettingsPageKey(SettingsPage.VOICE))
                },
            )
        }
    }
}
