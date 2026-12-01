# iOS Phase 6C — Alerts Data Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The iPhone keeps the same alert history as Android. When the app comes to the foreground, it catches up from the hub's retained `nidoo/push/history` message into a local Room database. The demo house gets its six demo alerts, alert media can be fetched over Ktor (LAN or gateway, with the Frigate login), and "Set up again" wipes the history. Nothing is shown yet: the alerts screen, the detail sheet and Security's recent alerts are 6D. On Android, behaviour and the on-disk database stay as they are.

**Architecture:** `:core:alerts` becomes a KMP library (`nidoo.kmp.library`, Android + iOS). The model, parser, repository, Room entities, DAO and database, history sync, demo seeder and media fetcher move to `commonMain`. Android keeps what needs Android: the database builder (framework SQLite, same `alerts.db` file), the video cache, `AlertText` with its Android strings, and the image cache factory. iOS builds the database with `BundledSQLiteDriver`. The media fetcher takes a `get` function, so Android passes the OkHttp `LanOrGatewayGet` and iOS passes `KtorLanOrGatewayGet`. Android stays on Hilt (`AlertsModule`), and iOS binds alerts in `iosModule`.

**Tech Stack:** Kotlin 2.4.20, AGP 9.5 (`com.android.kotlin.multiplatform.library`), Room 2.8.5 KMP + KSP 2.3.12 + the Room Gradle plugin, `androidx.sqlite:sqlite-bundled` (iOS only), Ktor 3.6.1, Coil 3.5.0, okio 3.17, atomicfu, Koin 4.2.2.

**Spec:** `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md` (§7.2 "Alerts store" row, §7.6, §9 "Existing Android installs upgrade in place", decision log 6A bullet: 6C = "Alerts data (Room KMP, media on Ktor, history sync on foreground)"). Previous plan: `docs/superpowers/plans/2026-11-27-ios-phase6b-voice.md` (same pattern). Ledger: `.superpowers/sdd/2026-11-27-ios-phase6c-alerts-data/progress.md`.

## Global Constraints

- "The Android app must never regress. Every step keeps `./gradlew check` and CI green." (§4)
- "Existing Android installs upgrade in place … the Room alerts database keep[s] [its] names, keys and serialized formats" (§9). `alerts.db`, schema version 2, tables `alerts` and `alert_meta`, columns, index and identity hash are unchanged. `core/alerts/schemas/**` must not change: check it with `git diff --exit-code core/alerts/schemas` after every build.
- Times stay epoch milliseconds in Room. `sent_at` in push data and history stays epoch seconds.
- Kotlin/Native test names can't contain commas. In commonTest, use `kotlin.test.Test`. KMP Android tests run with `testAndroidHostTest`, and Robolectric tests keep `@RunWith(AndroidJUnit4::class)` in `androidHostTest`.
- iOS tests run in CI only (`-Pnidoo.iosTests` locally). Never boot a Simulator.
- ci.yml task lists are `>-` folded scalars: a `#` line inside one is passed to Gradle, not a comment.
- Local verification: `./gradlew check -x :app:lintDebug --continue` (`:app:lintDebug` has a pre-existing MissingPermission).
- Commits: `git -c user.name=Gekkotron -c user.email=60887050+Gekkotron@users.noreply.github.com commit …`, and the message ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Branch: `feat/ios-phase6c-alerts-data` from `master` (already created at `996b441c`). The PR targets `master`.

## Rulings made while planning

- **Android keeps its framework SQLite.** The handoff's "bundled SQLite driver" is for iOS. On Android, `Room.databaseBuilder(context, AlertDatabase::class.java, "alerts.db")` sets no driver, so it keeps today's `SupportSQLiteOpenHelper`, today's file and today's Robolectric tests, and adds no native library to the APK. `sqlite-bundled` is an `iosMain` dependency only.
- **iOS database file:** `nidooCachePath(AlertDatabase.FILE)`, i.e. Application Support, excluded from backups. The history can be rebuilt from the hub's retained message, so it isn't backed up. The builder is `Room.databaseBuilder<AlertDatabase>(name = path.toString()).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()`.
- **Time model:** `kotlin.time.Instant` (stable in Kotlin 2.4, no opt-in) replaces `java.time.Instant` in `Alert`, `AlertParser`, `AlertRepository`, `DemoAlerts` and `DemoAlertSeeder`, and `kotlin.time.Duration` replaces `java.time.Duration`. Clocks default to `{ Clock.System.now() }`. Android consumers that still use `java.time` convert at their boundary with `toJavaInstant()` / `toKotlinInstant()`. The display code is unchanged: it moves to common in 6D.
- **Stays Android-only in 6C:** `AlertText` and its strings (they move to CMP resources with the screens in 6D), `VideoCache` (it relies on `java.io.File` mtimes; 6D ports it for `AVPlayer`), and the image cache's `create(context)`.
- **Moves to common but isn't bound on iOS until 6D:** `AlertMedia`, `AlertMediaKeyer`, `AlertImageCache` and `AlertMediaFetcher` (Coil 3 and okio are KMP). `java.io.IOException` becomes `okio.IOException`. `AlertImageCache.create(context)` becomes `fun alertImageCache(context: Context): AlertImageCache` in `androidMain`.
- **Media fetch:** `MediaFetcher(get: HttpGet, auth: MediaAuth? = null)` with `typealias HttpGet = suspend (url: String, maxBytes: Long, onProgress: (read: Long, total: Long?) -> Unit, headers: Map<String, String>) -> HttpGetResult` in `media/MediaFetcher.kt`. The status, 401-renew and failure mapping in `bytes()` is unchanged. Android passes `LanOrGatewayGet(routes, http, ::isLikelyLocalHost, log = { Log.w("NidooMedia", it) })::get`, and iOS passes the existing `KtorLanOrGatewayGet` single's `::get`.
- **Frigate origin check on Ktor:** `FrigateAuth.sameOrigin` parses with `io.ktor.http.Url` and accepts only `http`/`https` with a non-empty host. It compares the protocol name, the host (case-insensitive) and `Url.port` (Ktor fills in default ports, as OkHttp does). A string that fails to parse is not the same origin.
- **One Frigate config rule:** `suspend fun currentFrigateConfig(states: Flow<ProfileState>): FrigateConfig?` in `media/FrigateAuth.kt` (the first non-`Loading` state, as a Ready Direct profile, gives its `frigate`). Both DI sites pass `config = { currentFrigateConfig(profiles.state) }`.
- **History wiring is common:** `HistoryWiring` and `historyFilters` move from `:app` to `:core:alerts` `sync/`, as `HistoryWiring(states: Flow<ProfileState>, setExtra: suspend (Set<String>) -> Unit, sync: HistorySync, scope: CoroutineScope)`. This way `:core:alerts` doesn't depend on `:core:connection`. `start()` becomes idempotent (atomicfu guard). `HistorySync`'s `log` defaults to `{}`, and each DI site passes its logger (`Log.w("NidooHistory", …)` / `iosLog("NidooHistory", …)`).
- **Demo seeder is common:** `DemoAlertSeeder` moves from `:app` to `:core:alerts` `demo/`, with an atomicfu `atomic(false)` guard in place of `AtomicBoolean`.
- **"History sync on foreground" on iOS** needs no iOS-specific timer. The transport connects only in the foreground (`iosForeground()` → `ActiveTransport.setForeground`), and every (re)connect replays the subscriptions. The broker then redelivers the retained history, which `HistorySync` stores as a `retained` catch-up. Task 5 adds the test that pins the replay.
- **iOS start-up:** `MainViewController` resolves `HistoryWiring` and `DemoAlertSeeder` inside the `KoinApplication` content and starts both in a `LaunchedEffect(Unit)`.
- **iOS "Set up again":** `AppShellViewModel` gains `cleanup: SetUpAgainHook`, with `fun interface SetUpAgainHook { suspend fun run() }` in `:shared` commonMain. `setUpAgain()` runs `cleanup.run()` (best effort: a non-cancellation exception is swallowed) before `profiles.clear()`. `sharedModule` keeps `viewModelOf(::AppShellViewModel)`. iOS binds `SetUpAgainHook { get<AlertRepository>().reset() }`, and the shared test graphs bind a no-op.

## Review Focus

1. **An Android phone updated over a populated v2 `alerts.db`** opens it with every row, `clearedAt` included, and no migration or "identity hash mismatch" crash. Task 3 `migratedFileOpensWithTheCommonDatabase`, plus the unchanged schema check.
2. **The `@Transaction` DAO bodies on iOS's bundled driver:** a second upsert keeps the first `receivedAt`, the table trims to 200, and a history entry sent before "Clear all" never comes back. Task 3 `IosAlertDatabaseTest`.
3. **Coming back to the foreground on iOS after alerts arrived:** the history topic is subscribed again, and the retained message is stored and counted once. Task 5 `foregroundRestartReplaysTheSubscriptions` in `ActiveTransportTest`, and `retainedHistoryIsStoredOnIos` in `IosAlertDatabaseTest`.
4. **Frigate URLs written differently from the configured origin** (`http://nvr:5000` vs `http://NVR:5000/api/x`, an implicit `:80`/`:443`, `https` vs `http`, `ftp://`, garbage). The cookie goes only to the same origin. Task 4 `FrigateAuthTest`, now in commonTest, with the cases added there.
5. **"Set up again" on iOS after the demo:** the demo alerts are wiped, and choosing the demo again reseeds exactly six. Task 6 `setUpAgainRunsTheCleanupBeforeForgetting`, and the moved `DemoAlertSeederTest`.

---

### Task 1: `:core:alerts` becomes a KMP module, all code still Android

A pure move: no source file changes except the moves.

**Files:**
- Modify: `gradle/libs.versions.toml`: add `androidx-room-gradle-plugin = { module = "androidx.room:room-gradle-plugin", version.ref = "room" }`. In `[plugins]`, add `androidx-room` if the build resolves plugins from the catalog; otherwise the convention plugin applies it by id.
- Modify: `build-logic/convention/build.gradle.kts`: `implementation(libs.androidx.room.gradle.plugin)`.
- Rewrite: `build-logic/convention/src/main/kotlin/nidoo.room.gradle.kts` for KMP: plugins `com.google.devtools.ksp` + `androidx.room`; `room { schemaDirectory("$projectDir/schemas") }` (no `room.schemaLocation` ksp arg: the two conflict); `dependencies { add("kspAndroid", room-compiler) }`. `room-ktx` goes (Room 2.7+ runtime carries the coroutine APIs), and the runtime dependency moves to the module.
- Rewrite: `core/alerts/build.gradle.kts`: plugins `nidoo.kmp.library`, `org.jetbrains.kotlin.plugin.serialization`, `nidoo.room`. `kotlin { android { namespace = "com.gekkotron.nidoo.alerts"; androidResources { enable = true } } }`. commonMain: `api(libs.kotlinx.coroutines.core)`, `api(libs.kotlinx.serialization.json)`, `api(libs.coil.core)`, `api(project(":core:transport"))`, `implementation(project(":core:data"))`, `api(libs.androidx.room.runtime)`, `implementation(libs.atomicfu)`. androidHostTest: `junit4`, `kotlin("test-junit")`, `robolectric`, `androidx.test.ext.junit`, `mockwebserver`, `androidx.room.testing`, `kotlinx.coroutines.test`, as in `core/connection`. Keep the schema-assets hook for host tests: port it to the KMP variant API. If the KMP Android variant doesn't expose host-test assets, add `src/androidHostTest/assets` as a Gradle-copied directory from `schemas/`, never a checked-in copy.
- Move: `src/main/kotlin/**` → `src/androidMain/kotlin/**`; `src/main/res/**` → `src/androidMain/res/**`; `src/test/kotlin/**` → `src/androidHostTest/kotlin/**`; `src/test/resources/robolectric.properties` → `src/androidHostTest/resources/`.
- Modify: `.github/workflows/ci.yml`: `:core:alerts:test` → `:core:alerts:testAndroidHostTest`.

- [ ] **Step 1:** Make the moves and the build changes. Run `./gradlew :core:alerts:testAndroidHostTest :core:push:test :feature:alerts:test :app:testDebugUnitTest --continue`. Expected: PASS, with the same `:core:alerts` test count as `./gradlew :core:alerts:test` on `master` (99 `@Test`s in 12 classes; compare the JUnit XML totals).
- [ ] **Step 2:** Run `git diff --exit-code core/alerts/schemas`. Expected: exit 0.
- [ ] **Step 3:** Commit `build(alerts): :core:alerts is a KMP module (no code change)`.

### Task 2: The model, parser, repository and demo alerts on `kotlin.time`, in common

**Files:**
- Move to `src/commonMain/kotlin/com/gekkotron/nidoo/alerts/`: `Alert.kt`, `AlertParser.kt`, `PushTopics.kt`, `demo/DemoAlerts.kt`. `AlertRepository.kt` and `db/Mapping.kt` need the Room types, so they get the `kotlin.time` edits here but stay in androidMain until Task 3 moves them.
- Modify: the moved files. `java.time.Instant` → `kotlin.time.Instant`; `Instant.now()` → `Clock.System.now()`; `Instant::ofEpochSecond` → `Instant.fromEpochSeconds(it)`; `java.time.Duration.ofMinutes/ofHours` → `n.minutes` / `n.hours`; `now.minus(ago)` → `now - ago`. `AlertRepository`: `clock: () -> Instant = { Clock.System.now() }`, `clock().toEpochMilliseconds()`. `Mapping`: `toEpochMilliseconds()` / `Instant.fromEpochMilliseconds`.
- Modify consumers at their boundary, with no behaviour change: `core/push/.../AlertNotifier.kt` (`setWhen(alert.sentAt.toEpochMilliseconds())`), `core/push/src/test/.../AlertFixtures.kt`, `feature/alerts/.../ui/AlertRow.kt`, `ui/AlertDetailSheet.kt`, `presentation/DayGroups.kt` (`sentAt.toJavaInstant()`), and the tests in `feature/alerts`, `core/push` and `app` that pass a `java.time.Instant` (`.toKotlinInstant()`, or build the value as `kotlin.time.Instant`).
- Move tests to `src/commonTest/…`: `AlertParserTest.kt`, `PushTopicsTest.kt`, `demo/DemoAlertsTest.kt` (`org.junit.Test` → `kotlin.test.Test`, `java.time` → `kotlin.time`, rename any backticked name that contains a comma).

**Interfaces:**
- Produces: `Alert(… sentAt: kotlin.time.Instant, receivedAt: kotlin.time.Instant, loc: AlertLoc? = null)`; `AlertParser.fromData(data, receivedAt: Instant = Clock.System.now())`, `fromHistory(obj, now: Instant = …)`, `parseHistory(payload, now: Instant = …)`; `DemoAlerts.all(now: kotlin.time.Instant): List<Alert>`; `AlertRepository(dao: AlertDao, clock: () -> kotlin.time.Instant = { Clock.System.now() })`.

- [ ] **Step 1:** Make the moves and the edits. Run `./gradlew :core:alerts:testAndroidHostTest :core:alerts:compileKotlinIosSimulatorArm64 :core:push:test :feature:alerts:test :app:testDebugUnitTest --continue`. Expected: PASS. The commonTest tests run inside `testAndroidHostTest`, so the total is unchanged.
- [ ] **Step 2:** Commit `refactor(alerts): the alert model is common, on kotlin.time`.

### Task 3: Room in common, the iOS database on the bundled driver

**Files:**
- Move to commonMain `db/`: `AlertEntity.kt`, `AlertDao.kt`, `AlertDatabase.kt`, `Mapping.kt`, and `AlertRepository.kt` (left over from Task 2).
- Modify `AlertDatabase.kt`: drop `android.content.Context` and `create(context)`. Add `@ConstructedBy(AlertDatabaseConstructor::class)` and, in the same file, `@Suppress("KotlinNoActualForExpect") expect object AlertDatabaseConstructor : RoomDatabaseConstructor<AlertDatabase> { override fun initialize(): AlertDatabase }`. Entities, version (2), `exportSchema`, `AutoMigration(1, 2)`, `FILE = "alerts.db"` and the DAO SQL are unchanged.
- Create `src/androidMain/…/db/AlertDatabases.android.kt`: `fun alertDatabase(context: Context): AlertDatabase = Room.databaseBuilder(context.applicationContext, AlertDatabase::class.java, AlertDatabase.FILE).build()`, today's builder exactly, with no driver.
- Create `src/iosMain/…/db/AlertDatabases.ios.kt`: `fun alertDatabase(path: okio.Path): AlertDatabase` per the ruling, and `internal fun inMemoryAlertDatabase(): AlertDatabase` (`Room.inMemoryDatabaseBuilder<AlertDatabase>()` + `BundledSQLiteDriver()` + `Dispatchers.IO`) for the iOS test.
- Modify `core/alerts/build.gradle.kts`: `iosMain.dependencies { implementation(libs.androidx.sqlite.bundled) }`, with the catalog entry `androidx-sqlite-bundled = { module = "androidx.sqlite:sqlite-bundled", version = "<the androidx.sqlite version room-runtime 2.8.5 resolves to, read from ./gradlew :core:alerts:dependencies>" }`. Add `iosMain`'s okio if it isn't already transitive.
- Modify `nidoo.room.gradle.kts`: also `kspIosArm64` and `kspIosSimulatorArm64`.
- Modify call sites of `AlertDatabase.create(context)` → `alertDatabase(context)`: `app/.../di/AlertsModule.kt`.
- Modify `src/androidHostTest/…/db/AlertMigrationTest.kt`: add the test below.
- Create `src/iosTest/kotlin/com/gekkotron/nidoo/alerts/db/IosAlertDatabaseTest.kt`.
- Modify `.github/workflows/ci.yml`: add `:core:alerts:iosSimulatorArm64Test` to the iOS job list.

**Interfaces:**
- Produces: `fun alertDatabase(context: Context): AlertDatabase` (androidMain), `fun alertDatabase(path: okio.Path): AlertDatabase` (iosMain), `internal fun inMemoryAlertDatabase(): AlertDatabase` (iosMain).

- [ ] **Step 1: Write the Android upgrade test** in `AlertMigrationTest`:

```kotlin
@Test
fun migratedFileOpensWithTheCommonDatabase() = runBlocking {
    helper.createDatabase("upgrade.db", 1).use { db ->
        db.execSQL("INSERT INTO alerts (id, channel, severity, title, body, imageUrl, videoUrl, entityId, actionsJson, source, silent, resolved, sentAt, receivedAt) VALUES ('a1', 'camera', 'info', 'Driveway', 'Car', NULL, NULL, NULL, '[]', 'frigate', 0, 0, 1000, 2000)")
        db.execSQL("INSERT INTO alert_meta (`key`, value) VALUES ('clearedAt', 500)")
    }
    helper.runMigrationsAndValidate("upgrade.db", 2, true).close()
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val room = Room.databaseBuilder(context, AlertDatabase::class.java, "upgrade.db").build()
    try {
        val alert = room.alerts().byId("a1").first()!!.toAlert()
        assertEquals(2000L, alert.receivedAt.toEpochMilliseconds())
        assertEquals(500L, room.alerts().meta(AlertDao.CLEARED_AT))
    } finally { room.close() }
}
```

- [ ] **Step 2: Write `IosAlertDatabaseTest`** (iosTest, `kotlin.test`, each test on `inMemoryAlertDatabase()`, closed in a `finally`):
  - `upsertKeepsTheFirstReceivedAt`: upsert `DemoAlerts.all(t0)[0]`, then the same id with `receivedAt = t0 + 1.hours` and a new title; `byId` has the new title and the old `receivedAt`.
  - `trimKeepsTheNewest200`: upsert 201 alerts with `sentAt` = 1..201 s; `all(null).first().size == 200` and the one sent at 1 s is gone.
  - `clearAllBlocksOlderHistory`: `AlertRepository(dao) { t1 }.clearAll()`; `insertIfMissing` of an alert sent before `t1` is false and the table stays empty; one sent after `t1` is true.
  - `recentFiltersByChannel`: seed the six demo alerts; `recent(setOf(SECURITY, CAMERA), 5).first().map { it.id } == listOf("demo-security", "demo-camera")`.
  - `fileDatabaseSurvivesReopen`: `alertDatabase(tempPath)`, upsert, close, reopen, `byId` is found (temp path under `NSTemporaryDirectory()`, deleted after).
- [ ] **Step 3:** Make the moves, the `expect object` and the builders. Run `./gradlew :core:alerts:testAndroidHostTest :core:alerts:compileTestKotlinIosSimulatorArm64 :core:push:test :feature:alerts:test :app:testDebugUnitTest --continue`. Expected: PASS (one more Android test than before). If KSP rejects the `@Transaction open suspend fun` bodies on a native target, move those four bodies into `AlertRepository` as `dao` calls wrapped in `database.useWriterConnection { it.immediateTransaction { … } }`, give `AlertRepository` the database, and record that ruling in the ledger.
- [ ] **Step 4:** Run `git diff --exit-code core/alerts/schemas`. Expected: exit 0. A change here means the schema or the identity hash moved: stop and fix it, don't commit new JSON.
- [ ] **Step 5:** Commit `feat(alerts): Room in common, the iOS database on the bundled driver`.

### Task 4: Media fetch in common (Ktor on iOS)

**Files:**
- Move to commonMain `media/`: `MediaAuth.kt`, `MediaFetcher.kt`, `FrigateAuth.kt`, `AlertMedia.kt`.
- Modify `MediaFetcher.kt`: the constructor per the ruling. `android.util.Log`, `OkHttpClient`, the `io`, `isLanHost` and `log` parameters, and the `LanOrGatewayGet` construction go. Keep `MediaRoute`/`MediaRoutes` typealiases, `Media`, `MediaFailure`, `MediaException`, `MediaSource`.
- Modify `FrigateAuth.kt`: `sameOrigin` on Ktor `Url` per the ruling. Add `suspend fun currentFrigateConfig(states: Flow<ProfileState>): FrigateConfig?`.
- Modify `AlertMedia.kt`: `okio.IOException`, `kotlinx.coroutines.IO`. `AlertImageCache.Companion.create` moves out as `fun alertImageCache(context: Context): AlertImageCache` in `src/androidMain/…/media/AlertImageCaches.android.kt` (same directory `cacheDir/alerts/image`, same 64 MiB).
- Keep in androidMain: `VideoCache.kt`.
- Modify `app/.../di/AlertsModule.kt`: `frigateAuth` uses `currentFrigateConfig(profiles.state)`. `mediaFetcher` builds `LanOrGatewayGet(routes, http, ::isLikelyLocalHost, log = { Log.w("NidooMedia", it) })` and passes `::get`. `imageCache` → `alertImageCache(context)`.
- Modify `src/androidHostTest/…/media/MediaFetcherTest.kt`: its two factories build `LanOrGatewayGet(...)` with the parameters they pass today and hand `::get` to `MediaFetcher`. No assertion changes.
- Move `FrigateAuthTest.kt` → `src/commonTest/…/media/` (`kotlin.test`, no commas in names) and add `defaultPortsMatchExplicitOnes` (`http://nvr` vs `http://nvr:80/x` true; `https://nvr` vs `https://nvr:443/x` true), `schemeMustMatch` (`http://nvr:5000` vs `https://nvr:5000/x` false), `hostCaseIsIgnored` (`http://NVR:5000` vs `http://nvr:5000/x` true), `notAnHttpUrlIsNeverSameOrigin` (`ftp://nvr`, `nvr:5000`, `http://`, `::garbage` all false). Keep the existing cases.
- Create `src/commonTest/…/media/MediaFetcherRulesTest.kt` with a fake `HttpGet` that records calls:
  - `notFoundIsGone` (404 → `MediaFailure.Gone`), `goneIsGone` (410), `tooLargeIsUnavailable` (`HttpGetResult.TooLarge` → `Unavailable("too large")`), `noRouteIsNoRouteToTheMedia` (`Unavailable("no route")` → `Unavailable("no route to the media")`);
  - `a401WithAuthRenewsOnceAndRetries`: auth `Ready(a)`, then the renew gives `Ready(b)`. The get answers 401, then 200, and the second call carries `b`;
  - `a401WithoutAuthIsUnavailable`: no auth, 401 → `Unavailable("http 401")`, one call.

- [ ] **Step 1:** Write `MediaFetcherRulesTest` and the new `FrigateAuthTest` cases. Run `./gradlew :core:alerts:testAndroidHostTest`. Expected: the new tests fail to compile (`MediaFetcher(get = …)` doesn't exist).
- [ ] **Step 2:** Make the moves and edits. Run `./gradlew :core:alerts:testAndroidHostTest :core:alerts:compileTestKotlinIosSimulatorArm64 :core:push:test :feature:alerts:test :app:testDebugUnitTest --continue`. Expected: PASS.
- [ ] **Step 3:** Commit `feat(alerts): media fetch is common; Frigate origin check on Ktor`.

### Task 5: History sync, history wiring and the demo seeder in common

**Files:**
- Move to commonMain `sync/`: `HistorySync.kt` (`log: (String) -> Unit = {}`, `e::class.simpleName`, no `android.util.Log`).
- Move `app/src/main/kotlin/com/gekkotron/nidoo/connection/HistoryWiring.kt` → `core/alerts/src/commonMain/…/alerts/sync/HistoryWiring.kt` (package `com.gekkotron.nidoo.alerts.sync`), with the signature from the ruling and an idempotent `start()`. Move `app/src/test/.../connection/HistoryWiringTest.kt` → `core/alerts/src/commonTest/…/sync/` (`kotlin.test`, names without commas).
- Move `app/src/main/kotlin/com/gekkotron/nidoo/DemoAlertSeeder.kt` → `core/alerts/src/commonMain/…/alerts/demo/DemoAlertSeeder.kt` (`clock: () -> Instant = { Clock.System.now() }`, atomicfu guard). Move `app/src/test/.../DemoAlertSeederTest.kt` → `core/alerts/src/androidHostTest/…/demo/` (it uses Room through Robolectric; `now` becomes `kotlin.time.Instant`).
- Modify `app/.../di/AlertsModule.kt` (`HistorySync(active.messages(), repository, log = { Log.w("NidooHistory", it) })`, `HistoryWiring(profiles.state, shared::setExtra, sync, scope)`), plus the imports in `NidooApplication.kt`, `AppViewModel.kt` and any other `:app` file that names the moved classes.
- Modify `core/transport/src/commonTest/…/ActiveTransportTest.kt`: add the test below.
- Modify `core/alerts/src/iosTest/…/db/IosAlertDatabaseTest.kt`: add `retainedHistoryIsStoredOnIos`.

**Interfaces:**
- Produces: `HistorySync(messages: Flow<MqttMessage>, repository: AlertRepository, log: (String) -> Unit = {})` with `catchUp`, `acknowledge()`, `start(scope)`, `handle(payload, retained)`; `HistoryWiring(states, setExtra, sync, scope).start()`; `internal fun historyFilters(state: ProfileState): Set<String>`; `DemoAlertSeeder(states, repository, clock, scope).start()`.

- [ ] **Step 1: Write the replay test** in `ActiveTransportTest`, alongside `background closes after the grace period and foreground restarts`:

```kotlin
@Test
fun foregroundRestartReplaysTheSubscriptions() = runTest {
    val t = active(flowOf(TransportSpec.Demo))
    runCurrent()
    t.setSubscriptions(setOf("nidoo/push/history"))
    runCurrent()
    t.setForeground(false)
    advanceTimeBy(31.seconds)
    runCurrent()
    t.setForeground(true)
    runCurrent()
    assertEquals(setOf("nidoo/push/history"), created[1].fake.subscriptions)
}
```

Use the fake's own name for its current subscription set, which is whatever the existing `switching spec … replays subscriptions` test asserts on. If this test already passes, keep it as the guard; if it fails, fix `ActiveTransport` so that a restart replays the last set.
- [ ] **Step 2: Write `retainedHistoryIsStoredOnIos`:** on `inMemoryAlertDatabase()`, `HistorySync(emptyFlow(), repo).handle(<two-entry history JSON with sent_at seconds>, retained = true)` returns 2. Both ids are then in `all(null)`, `catchUp.value == 2`, and a second identical `handle` returns 0.
- [ ] **Step 3:** Make the moves. Run `./gradlew :core:transport:jvmTest :core:alerts:testAndroidHostTest :core:alerts:compileTestKotlinIosSimulatorArm64 :app:testDebugUnitTest --continue`. Expected: PASS.
- [ ] **Step 4:** Commit `refactor(alerts): history sync, its wiring and the demo seeder are common`.

### Task 6: iOS wiring, "Set up again", decision log

**Files:**
- Modify `shared/build.gradle.kts`: commonMain `implementation(project(":core:alerts"))`.
- Create `shared/src/commonMain/…/shared/SetUpAgainHook.kt`: `fun interface SetUpAgainHook { suspend fun run() }`.
- Modify `shared/src/commonMain/…/shared/AppShellViewModel.kt`: constructor `(profiles, preferences, sources, cleanup: SetUpAgainHook)`. `setUpAgain()` = `runCatching`-style best-effort `cleanup.run()` (rethrow `CancellationException`), then `profiles.clear()`, then `sources.reset()`.
- Modify the shared test graphs (`commonTest/.../AppShellViewModelTest.kt`, `di/SharedModuleTest.kt`, `androidHostTest/.../NidooAppTest.kt`, `iosTest/.../di/IosModuleTest.kt`): bind or pass `SetUpAgainHook {}` (a recording one in `AppShellViewModelTest`).
- Modify `shared/src/iosMain/…/shared/di/IosModule.kt`, adding:
  - `single { alertDatabase(nidooCachePath(AlertDatabase.FILE)) }`, `single { AlertRepository(get<AlertDatabase>().alerts()) }`;
  - `single { HistorySync(get<ActiveTransport>().messages(), get(), log = { iosLog("NidooHistory", it) }) }`;
  - `single { HistoryWiring(get<ProfileRepository>().state, get<SharedSubscriptions>()::setExtra, get(), get()) }`;
  - `single { DemoAlertSeeder(get<ProfileRepository>().state, get(), scope = get()) }`;
  - `single<MediaSource> { val lan: KtorLanOrGatewayGet = get(); MediaFetcher(lan::get, auth = FrigateAuth(config = { currentFrigateConfig(get<ProfileRepository>().state) }, post = lan::post)) }`. Resolve the `ProfileRepository` outside the lambda;
  - `single<SetUpAgainHook> { val alerts: AlertRepository = get(); SetUpAgainHook { alerts.reset() } }`.
- Modify `shared/src/iosMain/…/shared/MainViewController.kt`: inside the `KoinApplication` content, `val history = koinInject<HistoryWiring>(); val demo = koinInject<DemoAlertSeeder>(); LaunchedEffect(Unit) { history.start(); demo.start() }`, then `NidooApp()`.
- Modify `iosApp/` only if the link fails without it. `sqlite-bundled` ships its own SQLite in the Kotlin framework, so no `-lsqlite3` is expected. Check with `xcodebuild … -destination 'generic/platform=iOS Simulator' build` (it boots nothing).
- Modify `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md`: add a decision-log bullet "**2026-11-27, Phase 6C (Alerts data).**" stating the rulings above in prose (framework SQLite on Android and bundled on iOS, the iOS file excluded from backups, `kotlin.time`, what stays Android until 6D, `HttpGet`, the Ktor origin check, foreground catch-up through the replayed subscription, and the iOS set-up-again hook).

- [ ] **Step 1: Write the failing test** `setUpAgainRunsTheCleanupBeforeForgetting` in `AppShellViewModelTest`. A recording hook, called while the profile is still `Ready` (it records `profiles.state.value`), sees a `Ready` state. After `setUpAgain()` + `runCurrent()`, the hook ran once and the profile is cleared. Add `aFailingCleanupStillForgetsTheProfile` (the hook throws `IllegalStateException`, and the profile is still cleared). Run `./gradlew :shared:testAndroidHostTest`. Expected: compile failure (no `cleanup` parameter).
- [ ] **Step 2:** Implement the hook and the iOS wiring. Extend `IosModuleTest` with `alertsGraphResolves`: `get<AlertRepository>()`, `get<HistoryWiring>()`, `get<DemoAlertSeeder>()`, `get<MediaSource>()` and `get<SetUpAgainHook>()` resolve from `iosModule`. It runs in CI only.
- [ ] **Step 3:** Run `./gradlew check -x :app:lintDebug --continue` and `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 :shared:compileTestKotlinIosSimulatorArm64`, then the `xcodebuild` build above. Expected: all PASS, and `git diff --exit-code core/alerts/schemas` exits 0.
- [ ] **Step 4:** Commit `feat(ios): alert history, demo alerts and media fetch wired on iOS`, then commit the decision log as `docs: iOS phase 6C decision log`.

## After the tasks

Push the branch and open the PR "iOS phase 6C: Alerts data" against `master`. Its body lists what 6D adds (screen, sheet, Security's recent alerts, `AVPlayer`, `VideoCache` on iOS, the iOS `ImageLoader` with `AlertMediaFetcher`, `AlertText` on CMP strings). It also lists the iPhone checks: after a day with alerts, open the app and check that nothing crashes, and that the Xcode console shows no `NidooHistory` error. Watch CI, and fix what's red. Merge only when the user asks.
