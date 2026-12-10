# Hilt Removal Plan (after Phase 6E)

> **For agentic workers:** this is a decision and step plan. Each step below is its own kanban card. The card's worker writes the detailed task plan (TDD, checkbox steps) from the step section here. No code changes with this document.

**Goal:** Android builds its whole dependency graph with Koin, as iOS already does. Hilt, its Gradle plugin and its test runtime leave the build. The Hilt-to-Koin bridge (`KoinBridgeEntryPoint`) goes away with it.

**Decision:** move every Hilt user to Koin. Keep nothing on Hilt.

**Spec:** `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md` §9 ("Hilt is removed once nothing uses it"; Android-only bindings "stay in an Android-only Koin module") and the decision-log bullets 6A ("Removing Hilt is decided after 6E") and 6E ("no screen asks Hilt for a ViewModel any more, and Hilt builds the Android services and feeds Koin through the bridge"). Previous plan: `docs/superpowers/plans/2026-12-02-ios-phase6e-one-nav-host.md`. Kanban: T-539 (this plan).

**Surveyed on:** `origin/master` at `5f14a959` (after #68, 6E).

## 1. Where Hilt is today

Hilt is only in `:app`, at the composition root. No library or feature module uses Hilt: `grep` for `dagger`, `javax.inject`, `@HiltViewModel`, `@AndroidEntryPoint` and `@Module` outside `:app` finds nothing. The Android-only parts that the card expected to need Hilt don't use it:

- `:core:push` (`NidooMessagingService`, `ReplyReceiver`) reads `(applicationContext as PushComponentProvider).pushComponent()`.
- `:feature:widget` (`NidooWidget`, `VoiceGlanceWidget`, `WidgetConfigActivity`, `WidgetCodeActivity`) reads `WidgetComponentProvider.widgetComponent()`.
- `:feature:controls` (`NidooControlsService`) reads `ControlsComponentProvider.controlsComponent()`.
- WorkManager workers are built by plain factories (`PushWorkerFactory`, `PresenceWorkerFactory`, `WidgetWorkerFactory`). `NidooApplication.workManagerConfiguration` composes them. There is no `@HiltWorker`.
- Presence receivers: `PresenceBootReceiver` reads `NidooApplication.presenceGeofenceManager`. `PresenceTransitionReceiver` only enqueues work.

Every system entry point gets its dependencies from the `Application` through these interfaces. Hilt only fills the `Application`'s fields. So "keep Hilt for the Android-only workers" would keep a DI framework, KSP code generation and a second test runtime for 31 Android-only `@Provides` (62 in all) that Koin can declare the same way. That option is rejected (see §4).

### 1.1 Production files (16)

| File | What it binds or injects | Scope in Hilt | Target |
|---|---|---|---|
| `NidooApplication.kt` | `@HiltAndroidApp`; 13 `@Inject lateinit` fields: `ActiveTransport`, `PushComponent`, `AlertChannels`, `PushWorkerFactory`, `PresenceWorkerFactory`, `PresenceGeofenceManager`, `Lazy<ImageLoader>`, `PushWiring`, `HistoryWiring`, `WidgetComponent`, `WidgetMirror`, `VoiceWidgetSync`, `ControlsComponent`; starts Koin through the bridge | — | Koin: `startKoin` first in `onCreate`, fields become `by inject()` (step 1) |
| `MainActivity.kt` | `@AndroidEntryPoint`; `@Inject DemoAlertSeeder` (6E kept its timing) | — | Koin: `by inject()`, like its `PendingLinks` (step 1) |
| `di/AppModule.kt` | `@ApplicationScope CoroutineScope`, `OkHttpClient`, `TransportFactory` (`androidTransportFactory`), `ActiveTransport`, `SharedSubscriptions`, `MqttTransport`, `EntitySourceSession`, `EntitySource`, `ConnectionTester` | singletons; `MqttTransport` and `EntitySource` unscoped | Koin (step 1) |
| `di/DataModule.kt` | `SecretStore` (`KeystoreSecretStore`), `ProfileRepository`, `AppPreferences`, `EntityCache` | singletons | Koin (step 1) |
| `di/AlertsModule.kt` | `AlertDatabase`, `AlertRepository`, `DemoAlertSeeder`, `HistorySync`, `HistoryWiring`, `MediaRoutes`, `FrigateAuth`, `MediaFetcher`, `MediaSource`, `AlertImageCache`, `VideoCache`, `AlertsCleanup`, `ImageLoader` | singletons | Koin (step 1) |
| `di/AssistModule.kt` | `AssistClient` (`HttpAssistClient` over `LanOrGatewayGet`) | singleton | Koin (step 1) |
| `di/ClimateModule.kt` | `ClimateRepository` | singleton | Koin (step 1) |
| `di/DashboardsModule.kt` | `DashboardsRepository` | singleton | Koin (step 1) |
| `di/FlowsModule.kt` | `FlowsRepository` (`HttpFlowsClient` over `LanOrGatewayGet`) | singleton | Koin (step 1) |
| `di/HistoryModule.kt` | `HistoryClient` (`ProfileHistoryClient`, 1 MiB cap) | singleton | Koin (step 1) |
| `di/PushModule.kt` | `PushTargets`, `RegistrationStore`, `FcmTokens`, `OneShotPublisher`, `TopicPublisher`, `PushRegistrar`, `SetUpAgainCleanup`, `AlertChannels`, `AlertNotifier`, `AlertIngestor`, `ReplyFailureNotifier`, `PushComponent`, `PushWorkerFactory`, `PushWiring`, `PushStatusSource` | singletons; `TopicPublisher` unscoped | Koin, Android-only module (step 1) |
| `di/WorkModule.kt` | `RegistrationQueue`, `ReplyQueue` (WorkManager-backed) | singletons | Koin, its own module so tests can replace it (step 1) |
| `di/WidgetModule.kt` | `WidgetStoreModule`: `WidgetConfigStore`, `WidgetSnapshotStore`. `WidgetModule`: `WidgetScheduler`, `WidgetUpdater`, `WidgetEntities` (`HeadlessEntities`), `WidgetRefresher`, `WidgetComponent`, `WidgetMirror`, `VoiceWidgetSync` | singletons | Koin, the store module kept apart for tests (step 1) |
| `di/PresenceModule.kt` | `CurrentLocationSource`, `PresenceWorkerFactory`, `PresenceGeofenceManager`, `PresenceRefresher` | singletons | Koin, Android-only module (step 1) |
| `di/ControlsModule.kt` | `ControlsComponent` (`ControlsSession` over `WidgetEntities` and the live session) | singleton | Koin, Android-only module (step 1) |
| `di/KoinBridge.kt` | `@EntryPoint KoinBridgeEntryPoint` (18 getters) and `hiltBridgeModule`, which also binds `AlertReplies` (`ReplyQueueAlertReplies`), `NotificationPermission` (`PushNotificationPermission`), `SetUpAgainHook` and `NotificationStepHook`; `startNidooKoin` | factories that ask Hilt | Deleted. The four derived bindings move into the Android Koin modules; `startNidooKoin` keeps its `stopKoin()` first (step 1) |

`di/PushNotificationPermission.kt` has no Hilt in it and stays.

### 1.2 Test files (5)

| File | Hilt use | Target |
|---|---|---|
| `MainActivityTest.kt` (14 tests) | `@HiltAndroidTest`, `@Config(application = HiltTestApplication::class)`, `HiltAndroidRule`, `@Inject` of `RegistrationQueue`, `ActiveTransport`, `AlertRepository` | Plain `Application` (as today, the app's `onCreate` doesn't run), a Koin rule loading the production modules plus the test overrides, and fields read from Koin (step 1) |
| `KoinFromHiltRule.kt` | Starts Koin from Hilt's entry point | Replaced by a rule that starts Koin with the Android modules and the test overrides (step 1) |
| `TestDataModule.kt` | `@TestInstallIn(replaces = [DataModule])`: temp-file profile, preferences and entity cache; pass-through secrets (no AndroidKeyStore in Robolectric) | Koin override module (step 1) |
| `TestWidgetStoreModule.kt` | `@TestInstallIn(replaces = [WidgetStoreModule])`: temp-file widget stores | Koin override module (step 1) |
| `TestWorkModule.kt` | `@TestInstallIn(replaces = [WorkModule])`: `RecordingRegistrationQueue`, no-op `ReplyQueue` | Koin override module (step 1) |

`di/KoinBridgeTest.kt` has no Hilt annotations, but it tests the bridge through a fake `KoinBridgeEntryPoint`. Step 1 rewrites it as the graph test (§3, step 1).

### 1.3 Build files

- `app/build.gradle.kts`: `id("nidoo.hilt")`, `testImplementation(libs.hilt.android.testing)`, `kspTest(libs.hilt.compiler)`.
- `build-logic/convention/src/main/kotlin/nidoo.hilt.gradle.kts`: applies KSP and the Hilt plugin, adds `hilt-android` and `ksp(hilt-compiler)`.
- `build-logic/convention/build.gradle.kts`: `implementation(libs.hilt.gradle.plugin)`. `ksp.gradle.plugin` stays, because `nidoo.room` uses KSP.
- `gradle/libs.versions.toml`: `hilt`, `androidxHilt`, `hilt-gradle-plugin`, `hilt-android`, `hilt-compiler`, `hilt-android-testing`, `androidx-hilt-lifecycle-viewmodel-compose` (unused since 6E).
- `build-logic/convention/src/main/kotlin/nidoo.root.gradle.kts`: Kover excludes for Hilt's generated classes (`*Hilt_*`, `*_Factory`, `*_MembersInjector`, `*_HiltModules*`, `*_GeneratedInjector`, `*_ComponentTreeDeps`, `hilt_aggregated_deps.*`, `dagger.hilt.internal.*`).
- `README.md`: the module table says `:app` holds the "Hilt graph".

## 2. Rulings

- **Everything moves to Koin.** Android-only bindings (push, widgets, presence, controls, WorkManager queues) go into Android-only Koin modules in `:app/di`, as spec §9 planned.
- **One switch PR for the graph (step 1), then a build cleanup PR (step 2).** Going module by module would need a reverse bridge, with Koin started before Hilt's field injection and Hilt `@Provides` calling Koin. Types would then cross the bridge in both directions, and `MainActivityTest`'s three `@TestInstallIn` modules would move twice. The graph is 966 lines in one module, mostly a one-for-one translation, so a single switch is smaller and safer.
- **Scope mapping:** `@Singleton` → `single`; unscoped `@Provides` → `factory` (`EntitySource`, `MqttTransport`, `TopicPublisher`). Anything holding `EntitySource` stays a `factory` or a ViewModel, never a `single` (Koin gotcha from Phase 4). `@ApplicationContext` → `androidContext()`. `@ApplicationScope CoroutineScope` → an unqualified `single<CoroutineScope>`, as in `iosModule`. No feature Koin module asks for a `CoroutineScope` today, so the unqualified binding is free; check that again before relying on it.
- **Bindings that were already Koin stay as they are.** Feature modules (`homeModule`, `settingsModule`, `androidSettingsModule`, `voiceModule`, `androidVoiceModule`, `alertsModule`, `sharedModule`, …) keep their definitions and now resolve their inputs from the Android modules instead of `hiltBridgeModule`. Their lists don't change.
- **Startup order:** `startNidooKoin(this)` is the first statement of `NidooApplication.onCreate`, before any `by inject()` field is read. Everything `onCreate` starts today (`channels.ensure()`, `pushWiring`, `historyWiring`, `widgetMirror`, `voiceWidgetSync`, `presenceGeofenceManager`, the process-lifecycle observer on `transport`) still starts there, in the same order.
- **Eager vs lazy:** Hilt built every injected field's graph in `super.onCreate()`. Koin's `by inject()` builds a definition on first read. The objects whose constructors do work (`ActiveTransport` has an `init`; `EntitySourceSession`, `DemoAlertSeeder`, `DefaultPushStatusSource`, `HeadlessEntities` and `ControlsSession` launch or `stateIn`) are either read in `onCreate` by the `start()` calls or were already reached lazily through the bridge. `PushComponent`, `WidgetComponent` and `ControlsComponent` become lazy (built on the first FCM message, widget update or controls bind), and their constructors have no side effects. No `createdAtStart` needed.
- **Graph safety without Hilt's compile-time check:** step 1 adds a Koin graph test (see step 1). Koin reports a missing definition only at runtime, and in this app a missing definition would first show up in a background worker or the FCM service, where nobody sees the crash.
- **Not in scope:** sharing the platform-neutral half of the graph between `iosModule` and Android. That is optional step 3, after the switch.

## 3. Steps

Order: step 1, then step 2. Step 3 can follow step 1 at any time and doesn't depend on step 2.

### Step 1: build the Android graph with Koin (kanban T-562)

Size L. One PR. No visible change for the user.

1. **Test first.** Rewrite `di/KoinBridgeTest.kt` as `di/AndroidGraphTest.kt` (Robolectric, `@Config(application = Application::class)`). It starts Koin with the full Android module list (production modules, then the test overrides from item 5) and resolves:
   - every root the system entry points read: `PushComponent`, `WidgetComponent`, `ControlsComponent`, `PushWorkerFactory`, `PresenceWorkerFactory`, `PresenceGeofenceManager`, `ImageLoader`, `AlertChannels`, `PushWiring`, `HistoryWiring`, `WidgetMirror`, `VoiceWidgetSync`, `ActiveTransport`, `DemoAlertSeeder` and `PendingLinks`;
   - the four bindings the bridge used to derive (`AlertReplies`, `NotificationPermission`, `SetUpAgainHook`, `NotificationStepHook`);
   - each Koin ViewModel the shell builds. The bridge test already builds most of them: keep those cases.

   Keep the bridge test's behavioural checks: `EntitySource` is a new instance per resolution, `SetUpAgainHook` reaches `SetUpAgainCleanup`, and `NotificationStepHook` reaches `PushRegistrar.request()`. Optionally add Koin's static `verify()` (`org.koin.test.verify`) over the module list, with `Context` and `Application` as extra types. The test fails first because the modules don't exist yet.
2. **Koin modules.** Each `di/*Module.kt` becomes a Koin `Module` value in the same file, with the same bindings, comments and log tags. Suggested names: `appCoreModule` (AppModule), `appDataModule`, `appAlertsModule`, `appHubModule` (Assist, Climate, Dashboards, Flows, History; or keep one value per file), `appPushModule`, `appWorkModule`, `appWidgetStoreModule`, `appWidgetModule`, `appPresenceModule`, `appControlsModule`. `@ApplicationScope` and its qualifier annotation are deleted.
3. **Bridge out.** Delete `KoinBridgeEntryPoint` and `hiltBridgeModule`. Move `ReplyQueueAlertReplies`, `PushNotificationPermission`, `SetUpAgainHook { get<SetUpAgainCleanup>().run() }` and `NotificationStepHook { get<PushRegistrar>().request() }` into the push module. `startNidooKoin(app)` keeps its `stopKoin()` first (Robolectric creates a new `Application` per test in one process) and loads the Android modules before the feature modules. Expose the Android list as one value (for example `androidAppModules`) so the graph test and `MainActivityTest` load exactly what production loads.
4. **Entry points.** `NidooApplication`: remove `@HiltAndroidApp`, call `startNidooKoin(this)` first in `onCreate`, and turn the fields into `private val x: T by inject()`. `presenceGeofenceManager` stays public for `PresenceBootReceiver`. `imageLoader` stays lazy (`by inject()` is lazy). `MainActivity`: remove `@AndroidEntryPoint` and read `demoAlerts` with `by inject()`.
5. **Tests.** `TestDataModule`, `TestWidgetStoreModule` and `TestWorkModule` become Koin modules with the same definitions. They are loaded after the production modules, and the later definition wins (Koin 4 allows overrides by default; set `allowOverride(true)` explicitly in the rule). `KoinFromHiltRule` becomes a rule that calls the same start function with the overrides appended. `MainActivityTest` drops `@HiltAndroidTest`, `HiltAndroidRule` and `@Inject`, uses `@Config(application = Application::class)` so the app's `onCreate` still doesn't run (as with `HiltTestApplication`), and reads `RegistrationQueue`, `ActiveTransport` and `AlertRepository` from Koin in `@Before`. Its 14 tests otherwise don't change.
6. **Free smoke test.** About ten `:app` Robolectric tests (`DeepLinksTest`, `LicencesResourceTest`, `AlertImageLoaderTest`, `SetUpAgainCleanupTest`, the presence and connection tests) have no `@Config(application = …)`. They already run the real `NidooApplication.onCreate`, today with Hilt's production graph and Koin. After the switch they run the Koin-only startup, so they must stay green without changes. If one fails, the startup is wrong, not the test.
7. **Docs.** Add a decision-log bullet to the spec (§ decision log, dated): Android's graph is Koin, `KoinBridgeEntryPoint` is gone, the Android-only modules are listed, and the graph test replaces Hilt's compile-time check. Update `README.md`'s `:app` row ("Koin graph (Android modules)").
8. The Hilt Gradle plugin can stay applied for this PR: with no `@HiltAndroidApp` left it generates nothing. If its aggregating task fails on an app without a root, fold step 2 into this PR.

Verify: `./gradlew check -x :app:lintDebug --continue` (the known `MissingPermission` lint failure is pre-existing) and `:app:assembleDebug`. Build the release locally once (`:app:assembleRelease`, or `:app:minifyReleaseWithR8` if signing isn't set up), because CI builds only debug and R8 drops Hilt's keep rules with the library. Koin definitions are lambdas, so they need no keep rules. Install the debug build and check four cold starts: a push alert with the app killed, a widget tap with the app killed, Device controls from the power menu, and a reboot (geofence re-applied, `adb logcat -s NidooWidget` and the presence log). Leave the phone checks to the user if no device is attached.

### Step 2: drop Hilt from the build (kanban T-563)

Size S. After step 1 is merged.

- Remove `id("nidoo.hilt")`, `testImplementation(libs.hilt.android.testing)` and `kspTest(libs.hilt.compiler)` from `app/build.gradle.kts`. `:app` no longer needs KSP: check it has no other `ksp` dependency.
- Delete `nidoo.hilt.gradle.kts`. Remove `implementation(libs.hilt.gradle.plugin)` from `build-logic/convention/build.gradle.kts`, and keep the KSP plugin for `nidoo.room`.
- Remove `hilt`, `androidxHilt`, `hilt-gradle-plugin`, `hilt-android`, `hilt-compiler`, `hilt-android-testing` and `androidx-hilt-lifecycle-viewmodel-compose` from the version catalog. Grep the root `build.gradle.kts` and `settings.gradle.kts` for a Hilt plugin alias as well.
- Remove the Hilt patterns from Kover's excludes in `nidoo.root.gradle.kts`. Keep the non-Hilt ones (`*.BuildConfig`, `*.R`, `ComposableSingletons`, `KeystoreSecretStore`, QR). `*_Factory` matches only Dagger output in this repo: check with a grep before removing it.
- Check that `grep -rniE 'hilt|dagger' --include=*.kt --include=*.kts --include=*.toml --include=*.pro .` finds only docs and history.
- Verify as in step 1, plus Kover (`koverXmlReport` or whatever CI runs), because the coverage denominator changes.

### Step 3 (optional): one common core graph for Android and iOS (kanban T-564)

Size M, low priority. After step 1. It makes no visible change, and it is worth doing only if the two graphs start to drift.

`iosModule` and the new Android modules declare the same platform-neutral definitions: `SharedSubscriptions`, `MqttTransport`, `ClimateRepository`, `DashboardsRepository`, `EntitySourceSession`, the `EntitySource` factory, `ActiveTransport` (without the foreground feed), `AlertRepository`, `HistorySync`, `HistoryWiring`, `DemoAlertSeeder` and `AlertsCleanup`. Move them into one common Koin module in `:shared` commonMain, parameterised by a logger (`(tag, message) -> Unit`). Each platform module keeps only what differs: stores and paths, `SecretStore`, `TransportFactory` and links, HTTP (`OkHttp` `LanOrGatewayGet` on Android, `KtorLanOrGatewayGet` on iOS), media, alert replies, push, widgets, presence and controls. Extend `SharedModuleTest` (commonTest) to resolve the common module with fake platform inputs. iOS tests run in CI only, so never boot a Simulator.

## 4. Options rejected

- **Keep Hilt for the Android-only parts** (push, widgets, controls, presence, WorkManager). None of them uses Hilt directly (§1). Keeping Hilt would keep the bridge, two graph runtimes, KSP in `:app`, `HiltTestApplication` and `@TestInstallIn` in tests, and the "Koin starts after Hilt" ordering rule, all for 31 `@Provides` that Koin declares the same way.
- **Move module by module with a reverse bridge.** See §2: a two-way bridge, test modules that move twice, and no smaller diff in the end.

## 5. Risks to the system entry points

Each entry point keeps its current contract: a `*ComponentProvider` interface or a field on `NidooApplication`. Only the way the `Application` fills it changes. The process always runs `Application.onCreate` before any service, receiver, worker or widget callback, so Koin is started before they read anything, as long as `startNidooKoin` stays first in `onCreate`.

| Entry point | How it gets its graph | Risk | Guard |
|---|---|---|---|
| **WorkManager** (push registration and reply workers, presence workers, widget refresh) | `Configuration.Provider.workManagerConfiguration` reads `workerFactory`, `presenceWorkerFactory` and `widgets.refresher`; WorkManager starts on demand (the default initializer is removed in the manifest) | A worker run in a cold process started by JobScheduler, before the UI. If a field is read before `startKoin`, the worker crashes in the background and the work retries until it gives up. A missing Koin definition shows up the same way | `startNidooKoin` is the first line of `onCreate`. The graph test resolves both worker factories and `WidgetComponent`. Add a case that builds `workManagerConfiguration` from a started graph and asks its `workerFactory` for each worker class |
| **Glance widgets** (`NidooWidget`, `VoiceGlanceWidget`) and their activities (`WidgetConfigActivity`, `WidgetCodeActivity`) | `WidgetComponentProvider.widgetComponent()` | `WidgetComponent` becomes lazy, so it is built on the first widget update instead of at startup. A widget update in a cold process runs `onCreate` first, so this is safe. `WidgetMirror` and `VoiceWidgetSync` are still started in `onCreate` | The graph test resolves `WidgetComponent` and `WidgetMirror`. Phone check: widget tap with the app killed |
| **FCM** (`NidooMessagingService`, `ReplyReceiver` for the notification actions) | `PushComponentProvider.pushComponent()` → `ingestor`, `registrar`, `replies`, `presenceRefresher` | The FCM service often starts the process cold. `PushComponent` is now built on the first message, not at startup. `onNewToken` can arrive in a fresh process, which still runs `onCreate` first | The graph test resolves `PushComponent` and its four members. Phone check: alert with the app killed, and an action button |
| **Device controls** (`NidooControlsService`) | `ControlsComponentProvider.controlsComponent().session` | Built lazily on the first bind, from `WidgetEntities` and the live session, as Hilt built it | The graph test resolves `ControlsComponent`. Phone check: controls panel |
| **Presence** (`PresenceBootReceiver`, `PresenceTransitionReceiver`) | `NidooApplication.presenceGeofenceManager`; `PresenceWork.enqueue` → WorkManager | BOOT_COMPLETED arrives in a cold process. The field must stay readable from the receiver (public `by inject()`) | Graph test; `PresenceGeofenceManagerTest` and the presence worker tests stay green. Phone check: reboot |
| **Coil** (`SingletonImageLoader.Factory`) | `newImageLoader` → `imageLoader.get()` | Called lazily on the first image, after `onCreate` | The graph test resolves `ImageLoader`; `AlertImageLoaderTest` stays green |
| **Robolectric** | A new `Application` per test in one JVM | Koin is process-global: a test that starts Koin without stopping it breaks the next one | `startNidooKoin` keeps `stopKoin()` first, and the test rule stops Koin in `after()` |

## 6. Cards

| Step | Card | Blocked by |
|---|---|---|
| 1. Build the Android graph with Koin | T-562 | — |
| 2. Drop Hilt from the build | T-563 | T-562 |
| 3. (Optional) One common core graph for Android and iOS | T-564 | T-562 |
