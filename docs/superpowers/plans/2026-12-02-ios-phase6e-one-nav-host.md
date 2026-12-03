# iOS Phase 6E — One Nav Host Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Android and iOS run the same app shell. Android's `NidooNavHost` and `AppViewModel` in `:app` are deleted, and `MainActivity` shows the common `NidooApp` from `:shared`. Android keeps its notification step, its launch prompts, its licences page, its `VoiceActivity` and its deep links (`nidoo://alert/<id>`, `nidoo://history/<id>`, `nidoo://settings[/<page>]`). Its back stack still survives rotation and process death. iOS looks the same as after 6D.

**Architecture:** The keys, the back-stack rules and the link rules move to `:shared` commonMain. The keys become `@Serializable`, so the one host keeps a saveable `rememberNavBackStack` on both platforms. `AppShellViewModel` (Koin) becomes the only shell ViewModel. Android's extras reach it through two hooks: the existing `SetUpAgainHook` and a new `NotificationStepHook`. Pending links go through a `PendingLinks` singleton that `MainActivity` writes to. The host's platform-specific screens and effects come in through one `ShellPlatform` value. Its defaults are iOS's current behaviour, and Android overrides them.

**Tech Stack:** Kotlin 2.4.20, CMP 1.11.1, JetBrains navigation3-ui 1.1.2 (`rememberNavBackStack(SavedStateConfiguration, …)`), lifecycle-viewmodel-navigation3 2.10.0, kotlinx-serialization 1.11.0, Koin 4.2.2 (Hilt bridge on Android), Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md`: §7.5 ("the app shell (`NidooNavHost`, `MainTabs`) moves to common using the multiplatform Navigation 3 artifacts"), §9 (Koin next to Hilt), decision-log bullets 4C (the hosts merge in Phase 6), 6A (6E = "One nav host"; "Removing Hilt is decided after 6E") and 6D (Android keeps its own host until 6E). Previous plan: `docs/superpowers/plans/2026-12-02-ios-phase6d-in-app-alerts.md`. Ledger: `.superpowers/sdd/2026-12-02-ios-phase6e-one-nav-host/progress.md`.

## Global Constraints

- "The Android app must never regress. Every step keeps `./gradlew check` and CI green." (§4). `MainActivityTest`, `DeepLinksTest` and `LicencesResourceTest` must keep passing. Change only their imports.
- No push on iOS (§3): no notification step, no permission prompt and no deep link on iOS.
- Koin: anything holding `EntitySource` is a `factory` or a ViewModel, never a `single`. Android's bridge entries are `factory { bridge.x() }`, so Hilt keeps owning the lifetimes.
- Kotlin/Native test names can't contain commas. In commonTest, use `kotlin.test.Test` and camelCase names. Robolectric tests go in `shared/src/androidHostTest` with `@RunWith(AndroidJUnit4::class)`. Clear commonTest ViewModels inside `runTest` before `resetMain`.
- iOS tests run in CI only (`-Pnidoo.iosTests` locally). Never boot a Simulator. `xcodebuild … -destination 'generic/platform=iOS Simulator' build` boots nothing and is allowed.
- ci.yml task lists are `>-` folded scalars: a `#` line inside one is passed to Gradle.
- Local verification: `./gradlew check -x :app:lintDebug --continue`.
- Commits: `git -c user.name=Gekkotron -c user.email=60887050+Gekkotron@users.noreply.github.com commit …`, and the message ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Branch: `feat/ios-phase6e-one-nav-host` from `master` at `6b9e72c6` (already created). The PR targets `master`.

## Rulings made while planning

- **One shell ViewModel: `AppShellViewModel` on Koin, on both hosts.** Android's `AppViewModel` (Hilt) is deleted. Its extras map as follows:
  - Push registration after the notification step: `NotificationStepHook`. Android binds `registrar.request()`; iOS and the test graphs bind a no-op.
  - The push and widget cleanup: the existing `SetUpAgainHook`. Android binds `SetUpAgainCleanup.run()`. The ViewModel's best-effort `try` now covers Android too, which is safer than the old Android path.
  - `presence`: read by the Android platform from `AppPreferences`.
  - `pendingLink`: `PendingLinks`.
  - `demoAlerts.start()`: called from `MainActivity.onCreate`, through a Hilt `@Inject` field. The start is idempotent, and it keeps the old timing (activity creation), so `MainActivityTest`'s demo-alerts test still sees the seeder. iOS keeps starting it in `MainViewController`.
- **Links:** `AppLink` moves to `:shared` (`com.gekkotron.nidoo.shared.AppLink`). `DeepLinks` (Android `Uri` and `Intent` parsing) stays in `:app` and returns the shared type. `PendingLinks` is a Koin `single` in `sharedModule`, written by `MainActivity` (`by inject()`) and read by the shell. It survives rotation like the old activity ViewModel did. `opened(link)` clears only that link, so a second tap that arrives while the first one opens is not lost. iOS binds the same singleton and never writes to it.
- **Back stack:** the keys are `@Serializable` and listed once, in a polymorphic `SerializersModule` (`shellSavedState: SavedStateConfiguration`). The host uses `rememberNavBackStack(shellSavedState, root)` on both platforms, so Android keeps its rotation and process-death restore. iOS gets a saveable stack it doesn't strictly need, which is harmless. `:shared` applies the `nidoo.serialization` convention plugin.
- **Notification step:** `rootFor(profile, hasNotificationStep)` returns `NotificationsKey` only when the platform has a step. Without one (iOS), the shell calls `finishNotifications()` unseen, as it does today.
- **"Open device" save failures on Android** now use the common snackbar (`alert_device_save_failed`, already translated) instead of the Toast. The host passes `saveFailed` to `EntityControlSheet` on both platforms. `R.string.device_save_failed` in `:app` (en and fr) is deleted.
- **Insets:** Alerts and History never show the tab bar, so both hosts give them `ScaffoldDefaults.contentWindowInsets`. Android's `screenInsets` helper and its test go away.
- **`selectTab` takes a `MainTab`** (the shared signature). `MainTab.key()` becomes `internal` and non-null.
- **Where things live** (package `com.gekkotron.nidoo.shared`, `shared/src/commonMain/kotlin/com/gekkotron/nidoo/shared/`):
  - `ShellBackStack.kt`: the keys, `shellSavedState`, `rootFor`, `push`, `pop`, `resetToRoot`, `selectTab`, `showsTabBar`, `mainTab`, `key`.
  - `ShellLinks.kt`: `AppLink`, `PendingLinks`, `LinkAction`, `linkAction`, `linkDestinations`.
  - `ShellPlatform.kt`.
  - `NidooNavHost.kt`: the Scaffold, the tab bar, `NavDisplay` and its entries.
  - `NidooApp.kt`: the theme, the background, the root, the link effect and the voice overlay.
  - The Android platform: `app/src/main/kotlin/com/gekkotron/nidoo/navigation/AndroidShellPlatform.kt`.

## Review Focus

1. **Rotating the phone (or Android killing the app in the background) on the Energy tab or a Settings page:** the same screen comes back, not Home. Task 3 `recreatingTheActivityKeepsTheOpenScreen`, and Task 1 `everyKeySurvivesSaveAndRestore`.
2. **A notification tapped while the Rooms or notification step is still showing:** it waits, then opens on Home. Tapped during onboarding, it is dropped. Task 1 `linkActionFollowsTheRoot`, Task 2 `aLinkWaitsForRoomsThenOpensOnHome`.
3. **Two notifications tapped in quick succession:** the second one still opens. Task 1 `openedKeepsANewerLink`.
4. **Back from an alert opened by its notification:** returns to Home, and never closes the app. Task 2 `backFromALinkedAlertReturnsToHome`; Task 3 `anAlertLinkOpensTheSheetOnHome`.
5. **iOS after the merge:** the notification step never shows, and Licences is absent. Task 2 `withoutANotificationStepHomeIsReached`, `licencesShowOnlyWithAReport`.

---

### Task 1: Keys, back stack and links in common

**Files:**
- Modify: `shared/build.gradle.kts` (plugins: add `id("nidoo.serialization")`)
- Modify: `shared/src/commonMain/kotlin/com/gekkotron/nidoo/shared/ShellBackStack.kt`
- Create: `shared/src/commonMain/kotlin/com/gekkotron/nidoo/shared/ShellLinks.kt`
- Test: `shared/src/commonTest/kotlin/com/gekkotron/nidoo/shared/ShellBackStackTest.kt` (extend), `ShellLinksTest.kt` (new; ports `app/…/navigation/AlertLinkTest.kt` minus `screenInsets`)

**Interfaces:**
- Produces, all `internal` and `@Serializable`:
  - The existing keys: `OnboardingKey`, `RoomsKey`, `HomeKey`, `SettingsKey`, `SettingsPageKey(page: SettingsPage)`, `RoomOrderKey`, `EnergyKey`, `SecurityKey`, `AutomationsKey`, `HistoryKey(target: String)`, `AlertsKey`.
  - New keys: `NotificationsKey`, `LicencesKey` and `AlertDetailKey(id: String)`.
- `internal val shellSavedState: SavedStateConfiguration`: polymorphic `NavKey` with every key above.
- `internal fun rootFor(profile: ProfileState, hasNotificationStep: Boolean): NavKey?`. The order is: Loading → null; None or Locked → Onboarding; Ready + roomsPending → Rooms; Ready + notificationsPending + step → Notifications; otherwise Home.
- `internal fun MainTab.key(): NavKey` (non-null). `selectTab(stack, tab: MainTab)`, `push`, `pop`, `resetToRoot`, `showsTabBar` and `mainTab()` are unchanged.
- In `ShellLinks.kt`:
  - `sealed interface AppLink { data class Alert(val id: String); data class History(val entityId: String); data class Settings(val page: SettingsPage? = null) }`. It is public, because `:app` uses it.
  - `class PendingLinks { val link: StateFlow<AppLink?>; fun open(link: AppLink); fun opened(link: AppLink) }`. `opened` clears with `compareAndSet(link, null)`.
  - `internal enum class LinkAction { NONE, OPEN, DROP, WAIT }`.
  - `internal fun linkAction(root: NavKey, pending: AppLink?): LinkAction`.
  - `internal fun linkDestinations(link: AppLink): List<NavKey>`, with the same rules as Android's `NidooNavHost.kt` (`HistoryKey(HistoryTarget.Entity(id).encode())`, `SettingsKey` then `SettingsPageKey`).

- [ ] **Step 1: Write the tests.**
  - `ShellBackStackTest.rootFollowsTheProfile` is replaced by `rootFollowsTheProfileAndTheNotificationStep`. With `hasNotificationStep = true`, a Ready profile with `notificationsPending` and no rooms pending gives `NotificationsKey`. With `false` it gives `HomeKey`. Rooms pending wins over both. Loading gives null, and None and Locked give `OnboardingKey`.
  - `ShellKeysTest.everyKeySurvivesSaveAndRestore` (new file in the same folder) covers every key. One instance of each (`SettingsPageKey(SettingsPage.VOICE)`, `HistoryKey("entity:t")`, `AlertDetailKey("a1")`, plus all objects) is encoded with `Json { serializersModule = shellSavedState.serializersModule }` and `PolymorphicSerializer(NavKey::class)`. Each decodes back `assertEquals` to itself.
  - `ShellLinksTest` covers:
    - `linkActionFollowsTheRoot`: NONE for null; OPEN on Home; WAIT on Rooms and on Notifications; DROP on Onboarding; for `Alert("a1")`, `History("t")` and `Settings()`.
    - `eachLinkOpensItsScreen` and `aSettingsLinkWithAPageOpensThePageOverTheList`: values copied from `AlertLinkTest`.
    - `openedKeepsANewerLink`: `open(Alert("a"))`, `open(Alert("b"))`, `opened(Alert("a"))`, then `link.value == Alert("b")`. `opened(Alert("b"))` then gives null.
- [ ] **Step 2: Run them and see them fail.** Run `./gradlew :shared:testAndroidHostTest --tests '*ShellBackStackTest' --tests '*ShellKeysTest' --tests '*ShellLinksTest'` (commonTest runs in this compilation, as in CI). Expected: compilation fails on `NotificationsKey`, `shellSavedState`, `AppLink` and `PendingLinks`.
- [ ] **Step 3: Implement it.**
  - Apply the plugin.
  - Annotate the keys and add the three new ones.
  - Build `shellSavedState` with `SavedStateConfiguration { serializersModule = SerializersModule { polymorphic(NavKey::class) { subclass(…) } } }` from `androidx.savedstate.serialization`.
  - Change the `rootFor` signature and update its one caller in `NidooApp.kt` to `rootFor(p, hasNotificationStep = false)`, so iOS doesn't change yet.
  - Write `ShellLinks.kt`.
  - Android's `:app` keeps its own copies until Task 3. Nothing in `:app` changes here.
- [ ] **Step 4: Run them and see them pass.** Use the command from Step 2, then `./gradlew :shared:compileKotlinIosSimulatorArm64`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit**: `feat(shell): serializable keys and link rules in common`.

### Task 2: The one host in `:shared` (iOS unchanged, Android's extras ready)

**Files:**
- Create: `shared/src/commonMain/kotlin/com/gekkotron/nidoo/shared/ShellPlatform.kt`, `NidooNavHost.kt`, `NotificationStepHook.kt`
- Modify: `shared/src/commonMain/kotlin/com/gekkotron/nidoo/shared/NidooApp.kt` (keeps `NidooApp`, the root and the voice overlay; the Scaffold and `NavDisplay` move to `NidooNavHost.kt`), `AppShellViewModel.kt`, `di/SharedModule.kt`
- Modify: `shared/src/iosMain/kotlin/com/gekkotron/nidoo/shared/di/IosModule.kt` (`single<NotificationStepHook> { NotificationStepHook {} }`)
- Test: `shared/src/commonTest/…/AppShellViewModelTest.kt`, `shared/src/commonTest/…/di/SharedModuleTest.kt`, `shared/src/iosTest/…/di/IosModuleTest.kt` (bind or resolve the new types), `shared/src/androidHostTest/…/NidooAppTest.kt`

**Interfaces:**
- Consumes (Task 1): the keys, `shellSavedState`, `rootFor`, `AppLink`, `PendingLinks`, `linkAction` and `linkDestinations`.
- Produces:
  - `fun interface NotificationStepHook { suspend fun run() }`.
  - `AppShellViewModel(profiles, preferences, sources, cleanup: SetUpAgainHook, links: PendingLinks, notificationStep: NotificationStepHook)`, with `val pendingLink: StateFlow<AppLink?>` and `fun linkOpened(link: AppLink)`. `finishNotifications()` runs `profiles.finishNotifications()` in `try` and `notificationStep.run()` in `finally`.
  - `sharedModule` gains `single { PendingLinks() }`.
  - `@Immutable class ShellPlatform(...)`, which has these parameters:
    - `notificationsStep: (@Composable (onDone: () -> Unit) -> Unit)? = null`
    - `onHomeRoot: @Composable (ProfileState.Ready) -> Unit = {}`
    - `openVoice: (() -> Unit)? = null`: null shows the shell's voice overlay.
    - `licencesJson: (() -> String)? = null`: null hides Licences.
    - `settingsPage: @Composable (SettingsPage, SnackbarHostState) -> Unit`: defaults to `VoiceSettingsPage(snackbar)` for `SettingsPage.VOICE`.
    - `systemBars: @Composable (dark: Boolean) -> Unit = {}`
  - `@Composable fun NidooApp(platform: ShellPlatform = ShellPlatform(), shell: AppShellViewModel = koinViewModel())`.
  - `@Composable internal fun NidooNavHost(shell: AppShellViewModel, root: NavKey, profile: ProfileState, platform: ShellPlatform)`.
- What the host does:
  - The stack is `rememberNavBackStack(shellSavedState, root)`, followed by `LaunchedEffect(root) { resetToRoot(…) }`.
  - The link effect is declared after that effect and is keyed on `(pendingLink, root)`. OPEN pushes each `linkDestinations` entry, then calls `linkOpened(link)`. DROP calls `linkOpened(link)`.
  - `platform.onHomeRoot(profile)` runs while root is `HomeKey`. `NotificationsKey` shows `platform.notificationsStep!!(shell::finishNotifications)`.
  - `LicencesKey` shows `LicencesRoute(platform.licencesJson!!, onBack)`. `SettingsPageRoute(onOpenLicences = platform.licencesJson?.let { { push(backStack, LicencesKey) } })`.
  - `AlertDetailKey` shows `AlertDetailRoute(key.id, onDismiss = { pop(backStack, key) }, deviceSheet)`.
  - Home's mic calls `platform.openVoice ?: { voiceOpen = true }`.
  - `NidooApp` calls `platform.systemBars(dark)`, where `dark` is the theme's darkness: `NIGHT_GLASS` → true, `IVOIRE` → false, `SYSTEM` and null → `isSystemInDarkTheme()`. When the step is null and the profile has `notificationsPending`, it runs `LaunchedEffect(Unit) { shell.finishNotifications() }`.

- [ ] **Step 1: Write the tests.**
  - In `AppShellViewModelTest`:
    - `finishNotificationsRunsTheStepHook`: a recording `NotificationStepHook`. After `finishNotifications()`, the step is cleared and the hook ran once. The `finally` that runs it after a failed write is copied from Android's `AppViewModel` and reviewed, not tested (the real DataStore repository can't be made to throw).
    - `linkOpenedClearsOnlyThatLink`: through the ViewModel.
  - In `NidooAppTest`, give the test graph `single { PendingLinks() }` and `single { NotificationStepHook {} }`, then add:
    - `withoutANotificationStepHomeIsReached`: a new direct profile with `notificationsPending` and no rooms pending reaches Home, and `ProfileState.Ready.notificationsPending` becomes false.
    - `aPlatformStepShowsAfterRoomsAndItsDoneReachesHome`: `ShellPlatform(notificationsStep = { done -> Button(done) { Text("Step done") } })`.
    - `licencesShowOnlyWithAReport`: open Settings → About. "Open-source licences" is absent with `ShellPlatform()`. With `licencesJson = { "{\"libraries\":[],\"licenses\":{}}" }` it shows, and tapping it opens the page titled "Open-source licences" with a "Close" action. The JSON format is `licenceRows` in `feature/settings/…/licences/LicencesScreen.kt`.
    - `aLinkWaitsForRoomsThenOpensOnHome`: `links.open(AppLink.Settings())` during the Rooms step changes nothing. Finishing Rooms lands on Settings over Home, and back shows Home.
    - `anAlertLinkOpensTheSheetOnHome`: the demo plus a stored demo alert (the existing helper near line 476). `links.open(AppLink.Alert(id))` shows the detail sheet.
    - `backFromALinkedAlertReturnsToHome`: after the previous step, `Espresso.pressBack()` (or `compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }`) shows Home with the tab bar.
    - `aLinkDuringOnboardingIsDropped`: `links.open(AppLink.Alert("a1"))` on Welcome, then the demo. Home shows, no sheet opens, and `links.link.value == null`.
  - Every existing `NidooAppTest` test must keep passing. They are the iOS no-regression guard.
- [ ] **Step 2: Run them and see them fail.** Run `./gradlew :shared:testAndroidHostTest --tests '*NidooAppTest' --tests '*AppShellViewModelTest'`. Expected: compilation errors (`ShellPlatform`, `NotificationStepHook`, `PendingLinks` are not bound).
- [ ] **Step 3: Implement it.**
  - Split `NidooApp.kt` into `NidooApp.kt` and `NidooNavHost.kt` as described above.
  - Port the Android-only entries (`NotificationsKey`, `LicencesKey`, `AlertDetailKey`) from `app/…/navigation/NidooNavHost.kt`.
  - Pass `saveFailed` through in `deviceSheet` on every platform. This is already done on iOS.
  - `MainViewController` keeps `NidooApp()`.
- [ ] **Step 4: Run them and see them pass.** Run the Step 2 command, then `./gradlew :shared:allTests -x iosSimulatorArm64Test :shared:compileKotlinIosSimulatorArm64`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit**: `feat(shell): one nav host in shared with platform slots`.

### Task 3: Android runs the shared shell; decision log

**Files:**
- Delete: `app/src/main/kotlin/com/gekkotron/nidoo/navigation/NidooNavHost.kt`, `navigation/MainTabs.kt`, `AppViewModel.kt`; `app/src/test/kotlin/com/gekkotron/nidoo/navigation/AlertLinkTest.kt` (covered by Task 1)
- Create: `app/src/main/kotlin/com/gekkotron/nidoo/navigation/AndroidShellPlatform.kt`
- Modify: `app/src/main/kotlin/com/gekkotron/nidoo/MainActivity.kt`, `DeepLinks.kt` (drop the `AppLink` declaration, import `com.gekkotron.nidoo.shared.AppLink`), `di/KoinBridge.kt`, `app/build.gradle.kts` (drop `androidx.navigation3.runtime`, `.ui` and `lifecycle.viewmodel.navigation3` if nothing in `:app` imports them any more), `app/src/main/res/values{,-fr}/strings.xml` (drop `device_save_failed`)
- Move: `app/src/test/…/navigation/MainTabsTest.kt` and `AutomationsTabVisibilityTest.kt` → `shared/src/androidHostTest/kotlin/com/gekkotron/nidoo/shared/`. Change the package to `com.gekkotron.nidoo.shared`, drop the `screenInsets` and `NavKey`-selectTab cases already covered by `ShellBackStackTest`, and use `selectTab(stack, MainTab.X)`.
- Modify: `app/src/test/…/DeepLinksTest.kt` (imports only), `app/src/test/…/di/KoinBridgeTest.kt`, `app/src/test/…/MainActivityTest.kt` (two new tests)
- Modify: the spec's decision log (new 6E bullet), `README`/docs only if they name `NidooNavHost` in `:app` (`grep -rn NidooNavHost docs README.md`)

**Interfaces:**
- Consumes (Task 2): `NidooApp(platform)`, `ShellPlatform`, `NotificationStepHook`, `PendingLinks`, `SetUpAgainHook` and `sharedModule`.
- Produces:
  - `KoinBridgeEntryPoint` gains `entitySourceSession(): EntitySourceSession`, `setUpAgainCleanup(): SetUpAgainCleanup` and `pushRegistrar(): PushRegistrar`.
  - `hiltBridgeModule` gains `factory { bridge.entitySourceSession() }`, `factory<SetUpAgainHook> { SetUpAgainHook { bridge.setUpAgainCleanup().run() } }` and `factory<NotificationStepHook> { NotificationStepHook { bridge.pushRegistrar().request() } }`.
  - `startNidooKoin` adds `sharedModule`.
  - `@Composable fun rememberAndroidShellPlatform(): ShellPlatform` builds:
    - `notificationsStep = { NotificationsRoute(onDone = it) }`.
    - `onHomeRoot`: when the profile is a `ConnectionProfile.Direct`, `AskForNotificationsOnLaunch()`; always `WarnBackgroundDataOnLaunch(presence)`, with presence from `koinInject<AppPreferences>().presence.collectAsStateWithLifecycle()`.
    - `openVoice`: starts `Intent().setClassName(context, "com.gekkotron.nidoo.feature.voice.VoiceActivity")`.
    - `licencesJson`: reads `R.raw.aboutlibraries`.
    - `settingsPage = { page, snackbar -> AndroidSettingsPage(page, snackbar) }`.
    - `systemBars`: the `DisposableEffect(dark) { enableEdgeToEdge(…) }` moved from `MainActivity`, with `LIGHT_SCRIM` and `DARK_SCRIM`.
  - `MainActivity`:
    - `setContent { NidooApp(rememberAndroidShellPlatform()) }`.
    - `private val links: PendingLinks by inject()` (koin-android). `handleIntent` calls `DeepLinks.linkToOpen(intent)?.let(links::open)`.
    - `@Inject lateinit var demoAlerts: DemoAlertSeeder`, then `demoAlerts.start()` in `onCreate`.
    - `TesterUpdates`, `singleTop` and the `savedInstanceState == null` guard stay.

- [ ] **Step 1: Write the new `MainActivityTest` tests.**
  - `recreatingTheActivityKeepsTheOpenScreen`: open the demo, tap the Energy tab, then `compose.activityRule.scenario.recreate()`. Energy's title shows and Home's does not. Then do the same with Settings → Appearance page open: after `recreate()`, "Appearance" content still shows, and back returns to the Settings list.
  - `anAlertLinkOpensTheSheetOnHome`: open the demo, wait for the seeded demo alerts, read one id from the injected `AlertRepository`, then `compose.activityRule.scenario.onActivity { it.onNewIntent(Intent(Intent.ACTION_VIEW, Uri.parse("nidoo://alert/$id"))) }`. The detail sheet shows the alert's text. Back returns to Home with the tab bar.
  - Extend `KoinBridgeTest` so `SetUpAgainHook`, `NotificationStepHook`, `PendingLinks` and `AppShellViewModel` resolve from the started graph.
- [ ] **Step 2: Run them and see them fail.** Run `./gradlew :app:testDebugUnitTest --tests '*MainActivityTest' --tests '*KoinBridgeTest'`. Expected: the new bridge assertions fail (the types are not bound). `recreatingTheActivityKeepsTheOpenScreen` may already pass on the old host. That is fine: it is the guard for the switch.
- [ ] **Step 3: Implement the switch.**
  - Make the file changes above.
  - `grep -rn "AppViewModel\|navigation.NidooNavHost\|com.gekkotron.nidoo.AppLink" app feature` must print nothing afterwards.
  - Write the decision-log bullet **2026-12-02, Phase 6E (One nav host)**, in the style of the 6D bullet. It records:
    - the rulings above;
    - what Android keeps (step, prompts, licences, `VoiceActivity`, deep links, restore);
    - the one visible Android change (the save-failed snackbar);
    - that Hilt's removal is now open for decision.
- [ ] **Step 4: Verify.**
  - `./gradlew :app:testDebugUnitTest --tests '*MainActivityTest' --tests '*KoinBridgeTest' --tests '*DeepLinksTest'` → PASS. If it fails with "Cannot bind to port", re-run.
  - `./gradlew :shared:testAndroidHostTest` → PASS.
  - `./gradlew check -x :app:lintDebug --continue` → BUILD SUCCESSFUL.
  - `./gradlew :app:lintDebug` shows no new warnings other than the known MissingPermission.
  - `cd iosApp && xcodegen && xcodebuild -scheme Nidoo -destination 'generic/platform=iOS Simulator' build` → BUILD SUCCEEDED. Use the scheme name from `iosApp/project.yml`.
- [ ] **Step 5: Commit**: `feat(android): run the shared shell; drop NidooNavHost and AppViewModel`.

## After the tasks

- Final whole-branch review, then open the PR (`feat/ios-phase6e-one-nav-host` → `master`). Its body carries an Android phone checklist:
  - rotate on Energy and on a Settings page;
  - tap an alert notification with the app closed and with it open;
  - tap the Settings and History widget links;
  - check the notification step on a new direct setup, the voice mic opening `VoiceActivity`, and Licences;
  - check that a failed "Open device" save shows a snackbar.
  It also carries an iPhone checklist: the 6D items still behave.
- Watch CI until it is green. Merge only when the user asks.
- Then ask the user to decide whether to remove Hilt (spec decision log 6A bullet).
