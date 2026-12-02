# iOS Phase 6D — In-app Alerts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The iPhone shows its alerts. Security gets its "Recent alerts" section and "See all" opens the Alerts screen. A row opens the detail sheet, with the picture, the clip (played with `AVPlayer`), the action buttons and "Open device". "Set up again" forgets the alerts and their cached media, and a late history message can no longer bring the old house's alerts back, on either platform. On Android, nothing visible changes.

**Architecture:** `:feature:alerts` becomes a Compose Multiplatform module on Koin, like Security in 5B. Its ViewModels, screens and strings move to common. Android keeps Media3 (`VideoPlayer` is `expect`/`actual`) and its notification permission prompt. Android-only push code stays behind two small seams: `AlertReplies` for action replies and `NotificationPermission` for the banner. `:core:alerts` gains the video cache on okio, a common image loader, the reply publisher iOS uses, and a gate in `HistorySync`. The shared shell wires the section, the screen and the sheet on iOS. Android's nav host doesn't change until 6E.

**Tech Stack:** Kotlin 2.4.20, CMP 1.11.1 (resources, `UIKitViewController`), Koin 4.2.2, Coil 3.5.0 (`coil-compose` KMP), okio 3.17, Room 2.8.5 KMP, Media3 (Android), AVFoundation/AVKit (iOS), atomicfu.

**Spec:** `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md`: §3 (no push on iOS: alerts are in-app), §7.2 "Images" row, §7.5 ("iOS uses `AVPlayer` through `UIKitView` when alerts land"), §9 (installs upgrade in place), and decision-log bullets 6A (6D = "screen, detail sheet, Security's recent alerts, `AVPlayer`") and 6C (what was left Android-only for 6D). Previous plan: `docs/superpowers/plans/2026-11-27-ios-phase6c-alerts-data.md`. Ledger: `.superpowers/sdd/2026-12-02-ios-phase6d-in-app-alerts/progress.md`.

## Global Constraints

- "The Android app must never regress. Every step keeps `./gradlew check` and CI green." (§4)
- §9: the Room alerts database keeps its name, keys and format. `git diff --exit-code core/alerts/schemas` must stay clean. Cached clips keep their file names (`<safe id>-<sha1(url)[0..8]>.mp4`) and directories (`cacheDir/alerts/video`, `cacheDir/alerts/image`), so an updated phone still finds them.
- No push on iOS (§3): no notification banner, no permission prompt and no deep link on iOS.
- CMP strings: positional placeholders (`%1$d`, `%1$s`), a plain `'` (no `\'`), a single `%`. Package of `Res`: `com.gekkotron.nidoo.feature.alerts.resources`.
- iOS locale rule: `toUserNSLocale()` only for formats the locale derives (date/time styles, templates). Fixed patterns and numbers use `toNSLocale()`.
- Koin: anything holding `EntitySource` is a `factory` or a ViewModel, never a `single`.
- Kotlin/Native test names can't contain commas. In commonTest, use `kotlin.test.Test`. Robolectric tests stay in `androidHostTest` with `@RunWith(AndroidJUnit4::class)`. Clear commonTest ViewModels inside `runTest` before `resetMain`.
- iOS tests run in CI only (`-Pnidoo.iosTests` locally). Never boot a Simulator. `xcodebuild … -destination 'generic/platform=iOS Simulator' build` boots nothing and is allowed.
- ci.yml task lists are `>-` folded scalars: a `#` line inside one is passed to Gradle.
- Local verification: `./gradlew check -x :app:lintDebug --continue`.
- Commits: `git -c user.name=Gekkotron -c user.email=60887050+Gekkotron@users.noreply.github.com commit …`, and the message ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Branch: `feat/ios-phase6d-in-app-alerts` from `master` at `bcbb44f4` (already created). The PR targets `master`.

## Rulings made while planning

- **Replies on iOS publish directly.** The hub's producers read `nidoo/push/responses` themselves (push alerts spec §4), and `install_id` is `ProfileRepository.installId()`, already common. `DirectAlertReplies` publishes `{"id","action","install_id","ts"}` (QoS 1, not retained) through `ActiveTransport.publish`. It makes 3 attempts, 2 s and then 4 s apart, and each attempt gets 10 s. The demo answers "Sent" without publishing, as `ReplyWorker` does. The attempts run in the app scope, so closing the sheet doesn't drop a reply. Android keeps WorkManager behind `ReplyQueueAlertReplies`.
- **The race fix is a gate in `HistorySync`, on both hosts.** `handle()` runs under a `Mutex` and drops messages while the sync is inactive. `forget()` closes the gate, resets the repository and zeroes `catchUp` under that lock. `HistoryWiring` calls `setActive(filters.isNotEmpty())` before each `setExtra(filters)`, so only the next direct profile reopens the gate. The cleanup stays before `profiles.clear()`, because Android's push unregister needs the old profile.
- **One cleanup for alerts:** `AlertsCleanup(history, images, videos).run()` runs `history.forget()`, then clears the image and video caches. Each step is best effort. Android's `SetUpAgainCleanup` calls it in place of its own three steps, and the iOS `SetUpAgainHook` is `AlertsCleanup.run()`.
- **Notifications keep Android's `AlertText`.** `AlertNotifier.build` is synchronous, as the Glance widget was in 3. The parsing rule moves to common (`frigateSentence(alert)`), and two renderers use it: Android's `AlertText.body(alert, resources)` for notifications, and the common composable `alertBody(alert)` on CMP strings. The channel names and the Frigate strings are copied into the feature's CMP resources. `:core:push` and `:core:alerts` keep their Android copies for notifications.
- **Dates:** `:core:format` gains `LocalDay`, `localDay(epochSeconds, timeZoneId)`, `formatMediumDate(day, locale)` and `formatMediumDateTime(epochSeconds, locale, timeZoneId)`, with the JVM on `java.time` and iOS on Foundation styles. The relative time ("5 min. ago") is `expect`/`actual` inside the feature. Android keeps `DateUtils`, which needs Android and not the JVM `:core:format`, and iOS uses `NSRelativeDateTimeFormatter` (abbreviated). "Just now" under 60 s stays a common string.
- **Video:** `VideoCache` moves to common on okio. File names are unchanged (okio's `sha1().hex()` matches `MessageDigest`). The LRU "touch" is `internal expect fun setLastModified(path, millis)`: `java.io.File` on Android, `NSFileManager` `NSFileModificationDate` on iOS. `VideoState.Ready(path: okio.Path)`. `VideoPlayer(path)` is `expect`/`actual`. iOS uses an `AVPlayerViewController` in a `UIKitViewController`: it plays on open, pauses on `ON_STOP`, and is emptied on dispose. The audio session is left alone, so a clip follows the silent switch.
- **Images on iOS:** `alertImageLoader(context: PlatformContext, source, cache)` and `alertImageCache(directory: Path)` move to common. iOS stores both caches under `nidooCachePath("alerts/image")` and `nidooCachePath("alerts/video")` (backups off), and `MainViewController` installs the loader with `setSingletonImageLoaderFactory`.
- **"Open device" on iOS:** `DeviceSheet` gains a fourth parameter, `onSaveFailed`. The iOS shell passes it to `EntityControlSheet`. `AlertDetailRoute` handles it by closing the device sheet and showing `alert_device_save_failed` on its own snackbar. Android's lambda ignores it and keeps its Toast.
- **iOS shows no notification banner:** `NoNotificationPermission` (`off = flowOf(false)`), and the "Turn on" enabler is `expect`/`actual` (iOS returns a no-op).
- **Android stays on its nav host:** the deep link, `AlertsKey` and `AlertDetailKey` in `NidooNavHost` keep working with `koinViewModel()`. iOS adds its own `AlertsKey` in `:shared`. 6E merges the two hosts.

## Review Focus

1. **"Set up again" while the old hub is still sending history:** none of the old alerts come back, and once the next direct house is set up its history is stored again. Task 3 `forgetDropsLateHistoryUntilTheNextProfile`, `wiringActivatesTheSyncBeforeSubscribing`.
2. **An updated Android phone with clips already cached:** a clip opens from the cache without downloading again. Task 2 `clipFileNameIsUnchanged`.
3. **A double tap on an action, or a tap with the hub unreachable on iOS:** one publish, then "Couldn't send" after the retries, never a spinner forever. Task 4 `aDoubleTapPublishesOnce`, `aHungPublishCountsAsAFailedAttempt`, `givesUpAfterThreeAttempts`.
4. **An alert sent at 00:30 Paris time (23:30 UTC):** it is filed under the local day, not the UTC one. Task 1 `localDayUsesTheGivenZone`, Task 5 `groupByDayUsesTheLocalZone`.
5. **A French phone:** the Frigate body, the channel chips, the day headers and "il y a 5 min" are all French on both hosts. Task 6 `AlertBodyTest` (fr), `RelativeTimeTest` (iOS fr), plus the existing `AlertRowLocaleTest`.

---

### Task 1: Days and date-times in `:core:format`

**Files:**
- Create: `core/format/src/commonMain/kotlin/com/gekkotron/nidoo/format/Days.kt`, `src/jvmMain/…/Days.jvm.kt`, `src/iosMain/…/Days.ios.kt`
- Test: `core/format/src/commonTest/kotlin/com/gekkotron/nidoo/format/DaysTest.kt`

**Interfaces:**
- Produces: `data class LocalDay(val year: Int, val month: Int, val day: Int) { val epochDay: Long }` (days since 1970-01-01, computed in common with the days-from-civil algorithm); `expect fun localDay(epochSeconds: Long, timeZoneId: String? = null): LocalDay`; `expect fun formatMediumDate(day: LocalDay, locale: FormatLocale): String`; `expect fun formatMediumDateTime(epochSeconds: Long, locale: FormatLocale, timeZoneId: String? = null): String`. A null zone means the system zone.

- [ ] **Step 1: Write `DaysTest`**:
  - `epochDayCountsFrom1970`: `LocalDay(1970, 1, 1).epochDay == 0L`, `LocalDay(2025, 12, 2).epochDay == 20424L`, `LocalDay(1969, 12, 31).epochDay == -1L`.
  - `localDayUsesTheGivenZone`: `1764631800L` (2025-12-01T23:30Z) is `LocalDay(2025, 12, 2)` in `"Europe/Paris"` and `LocalDay(2025, 12, 1)` in `"UTC"`.
  - `mediumDateInEnglish`: `formatMediumDate(LocalDay(2025, 12, 2), formatLocale("en-US")) == "Dec 2, 2025"`.
  - `mediumDateInFrench`: the result for `fr-FR` contains `"2"`, `"déc"` and `"2025"`.
  - `mediumDateTimeHasDateAndTime`: `formatMediumDateTime(1764631800L, formatLocale("en-US"), "UTC")` contains `"Dec 1, 2025"` and `"11:30"`.
- [ ] **Step 2:** Run `./gradlew :core:format:jvmTest`. Expected: compile failure (`LocalDay` unresolved).
- [ ] **Step 3: Implement.** JVM: `LocalDate`/`ZonedDateTime`, `DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)` and `ofLocalizedDateTime(MEDIUM, SHORT)` `.withLocale(locale)`. iOS: an `NSCalendar` (Gregorian, zone from `timeZoneId`) for `localDay`. `formatMediumDate` formats noon of that day in the system zone, so a DST change never shifts it. Both formatters are `NSDateFormatter` with `dateStyle = Medium` (and `timeStyle = Short` for date-times) and `locale = locale.toUserNSLocale()`, cached in `FormatterCache` like the existing ones.
- [ ] **Step 4:** Run `./gradlew :core:format:jvmTest :core:format:compileTestKotlinIosSimulatorArm64`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(format): local days and medium dates on both platforms`.

### Task 2: Alert media in common (video cache on okio, one image loader)

**Files:**
- Move: `core/alerts/src/androidMain/…/media/VideoCache.kt` → `src/commonMain/…/media/VideoCache.kt`.
- Create: `src/commonMain/…/media/FileTimes.kt` (`internal expect fun setLastModified(path: Path, millis: Long): Boolean`), `src/androidMain/…/media/FileTimes.android.kt`, `src/iosMain/…/media/FileTimes.ios.kt`, `src/androidMain/…/media/VideoCaches.android.kt`.
- Modify: `media/AlertMedia.kt` (add the common `alertImageCache(directory)` and `alertImageLoader`), `AlertImageCaches.android.kt` (delegates), `app/.../di/AlertsModule.kt` (drop the local `alertImageLoader`, call the common one; `videoCache(context, source)`).
- Move test: `src/androidHostTest/…/media/VideoCacheTest.kt` → `src/commonTest/…/media/VideoCacheTest.kt` (`kotlin.test`, a temp dir under `FileSystem.SYSTEM_TEMPORARY_DIRECTORY`, deleted after).

**Interfaces:**
- Produces: `class VideoCache(dir: okio.Path, source: MediaSource, capBytes: Long = 200 MiB, clipLimit: Long = 25 MiB, io: CoroutineDispatcher = Dispatchers.IO, now: () -> Long = { Clock.System.now().toEpochMilliseconds() })` with `fun file(alertId: String, url: String): Flow<VideoState>` and `fun clear()`; `VideoState.Ready(val path: okio.Path)`; `fun videoCache(context: Context, source: MediaSource): VideoCache` (androidMain, same `cacheDir/alerts/video`); `fun alertImageCache(directory: okio.Path): AlertImageCache` (common, 64 MiB); `fun alertImageLoader(context: PlatformContext, source: MediaSource, cache: AlertImageCache): ImageLoader` (common).

- [ ] **Step 1: Write the new test** in the moved `VideoCacheTest`: `clipFileNameIsUnchanged`. `file("a1", "http://nvr:5000/api/events/abc/clip.mp4")` emits `Ready(dir / "a1-f82233eb.mp4")`. Keep every existing case (hit, one download per clip, LRU eviction keeps the newest, a failure is `Failed`, `clear()`), with `File` → `Path`.
- [ ] **Step 2:** Run `./gradlew :core:alerts:testAndroidHostTest`. Expected: compile failure (`VideoState.Ready.path`).
- [ ] **Step 3: Implement.** `FileSystem.SYSTEM`; `url.encodeUtf8().sha1().hex()`; the per-clip locks are a map guarded by an atomicfu `SynchronizedObject`; `touch` = exists, size > 0 and `setLastModified(path, now())`; eviction sorts by `metadata(path).lastModifiedAtMillis`. iOS actual: `NSFileManager.defaultManager.setAttributes(mapOf(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)), ofItemAtPath = path.toString(), error = null)`. Update the Android consumers of `VideoState.Ready.file` (`feature/alerts` `AlertDetailSheet`'s `playerContent` gets `path.toFile()` for now).
- [ ] **Step 4:** Run `./gradlew :core:alerts:testAndroidHostTest :core:alerts:compileTestKotlinIosSimulatorArm64 :feature:alerts:test :app:testDebugUnitTest --continue`. Expected: PASS. Then `git diff --exit-code core/alerts/schemas` exits 0.
- [ ] **Step 5:** Commit `refactor(alerts): video cache and image loader are common`.

### Task 3: A gate in the history sync, and one alerts cleanup

**Files:**
- Modify: `core/alerts/src/commonMain/…/sync/HistorySync.kt`, `sync/HistoryWiring.kt`.
- Create: `core/alerts/src/commonMain/…/AlertsCleanup.kt`.
- Modify: `app/src/main/kotlin/com/gekkotron/nidoo/SetUpAgainCleanup.kt` (constructor `(registrar, replies, alerts: AlertsCleanup, resetWidgets, dismissNotifications)`; steps: unregister, cancel replies, dismiss notifications, `alerts.run()`, reset widgets), `app/.../di/PushModule.kt`, `app/.../di/AlertsModule.kt` (`@Provides @Singleton fun alertsCleanup(history, images, videos)`).
- Tests: `core/alerts/src/androidHostTest/…/sync/HistorySyncTest.kt`, `src/commonTest/…/sync/HistoryWiringTest.kt`, `src/androidHostTest/…/AlertsCleanupTest.kt`, `app/src/test/.../SetUpAgainCleanupTest.kt`.

**Interfaces:**
- Produces: `HistorySync.setActive(active: Boolean)` (suspend), `HistorySync.forget()` (suspend: inactive, `repository.reset()`, `catchUp = 0`); `HistoryWiring(states, setExtra, sync, scope, setActive: suspend (Boolean) -> Unit = sync::setActive)` (existing call sites unchanged); `class AlertsCleanup(history: HistorySync, images: AlertImageCache, videos: VideoCache) { suspend fun run() }`.

- [ ] **Step 1: Write the failing tests.**
  - `HistorySyncTest.forgetDropsLateHistoryUntilTheNextProfile`: handle a two-alert history, `forget()`, and `all(null)` is empty with `catchUp == 0`. A `handle` of the same JSON returns 0 and stores nothing. After `setActive(true)`, it returns 2.
  - `HistorySyncTest.forgetWaitsForAMessageInProgress`: a repository whose `insertIfMissing` suspends on a `CompletableDeferred`. Start `handle`, call `forget()` in another coroutine, and check `forget` hasn't finished. Complete the deferred: the table ends empty.
  - `HistoryWiringTest.wiringActivatesTheSyncBeforeSubscribing`: record `setActive` and `setExtra` calls in one list (subclass `HistorySync` is closed, so give `HistoryWiring` a `setActive: suspend (Boolean) -> Unit = sync::setActive` parameter and record through it). `Ready(Direct)` gives `[active(true), extra({HISTORY})]`, then `None` gives `[active(false), extra({})]`, in that order.
  - `AlertsCleanupTest.cleanupClearsHistoryImagesAndVideos` and `aFailingStepDoesNotStopTheOthers`: a `VideoCache` whose dir is a regular file, so `clear()` throws. Images and history are still cleared.
  - `SetUpAgainCleanupTest`: replace the repository/image/video assertions with "the alerts cleanup ran once, after unregister".
- [ ] **Step 2:** Run `./gradlew :core:alerts:testAndroidHostTest :app:testDebugUnitTest --continue`. Expected: compile failures.
- [ ] **Step 3: Implement** per the rulings. `handle` keeps its signature. A message handled while inactive returns 0 and logs nothing.
- [ ] **Step 4:** Run the command from Step 2 plus `:core:alerts:compileTestKotlinIosSimulatorArm64`. Expected: PASS.
- [ ] **Step 5:** Commit `fix(alerts): set up again can't be refilled by a late history message`.

### Task 4: Alert replies behind a common seam

**Files:**
- Create: `core/alerts/src/commonMain/…/reply/AlertReplies.kt`, `reply/DirectAlertReplies.kt`; test `src/commonTest/…/reply/DirectAlertRepliesTest.kt`.
- Create: `core/push/src/main/kotlin/com/gekkotron/nidoo/push/ReplyQueueAlertReplies.kt`; test `core/push/src/test/…/ReplyQueueAlertRepliesTest.kt`.

**Interfaces:**
- Produces: `enum class ReplyOutcome { SENT, FAILED }`; `fun interface AlertReplies { suspend fun send(alertId: String, actionId: String, label: String): ReplyOutcome }`; `class DirectAlertReplies(publish: suspend (topic: String, payload: ByteArray) -> Unit, states: Flow<ProfileState>, installId: suspend () -> String, scope: CoroutineScope, clock: () -> Instant = { Clock.System.now() }, retryDelays: List<Duration> = listOf(2.seconds, 4.seconds), attemptTimeout: Duration = 10.seconds) : AlertReplies`; `class ReplyQueueAlertReplies(queue: ReplyQueue) : AlertReplies`.

- [ ] **Step 1: Write `DirectAlertRepliesTest`** (`runTest`, `scope = backgroundScope`, a recording fake `publish`):
  - `publishesTheReplyPayload`: Ready Direct, install id `"i1"`, clock at epoch second 1700000000. One publish to `PushTopics.RESPONSES` whose JSON is `{"id":"a1","action":"open","install_id":"i1","ts":1700000000}`. Result `SENT`.
  - `demoSucceedsWithoutPublishing`: `Ready(Demo)` gives `SENT` and zero publishes.
  - `noProfileFails`: `ProfileState.None` gives `FAILED` and zero publishes.
  - `retriesThenSucceeds`: publish throws twice, then returns: `SENT`, 3 publishes, and the same `ts` each time.
  - `givesUpAfterThreeAttempts`: publish always throws: `FAILED`, 3 publishes.
  - `aHungPublishCountsAsAFailedAttempt`: publish `awaitCancellation()`s: `FAILED` after virtual time ≥ 30 s + 6 s.
  - `aDoubleTapPublishesOnce`: two concurrent `send("a1", "open", …)` calls while the first publish is suspended: one publish, and both get `SENT`.
- [ ] **Step 2: Write `ReplyQueueAlertRepliesTest`**: with a fake `ReplyQueue` whose `state(id)` emits `PENDING`, then `SENT`, `send` returns `SENT`. With `FAILED`, it returns `FAILED`.
- [ ] **Step 3:** Run `./gradlew :core:alerts:testAndroidHostTest :core:push:test --continue`. Expected: compile failures.
- [ ] **Step 4: Implement.** In-flight sends are a `Map<String, Deferred<ReplyOutcome>>` under a `Mutex`, keyed `"$alertId/$actionId"` and removed on completion. An attempt is `withTimeoutOrNull(attemptTimeout) { publish(…); true }` with non-cancellation exceptions caught (never `withTimeout`, whose timeout is a `CancellationException`).
- [ ] **Step 5:** Run Step 3's command. Expected: PASS.
- [ ] **Step 6:** Commit `feat(alerts): replies behind AlertReplies; a direct publisher for iOS`.

### Task 5: `:feature:alerts` on Kotlin Multiplatform and Koin (presentation in common)

The screens stay in `androidMain` in this task. Task 6 moves them.

**Files:**
- Rewrite: `feature/alerts/build.gradle.kts`, after `feature/security/build.gradle.kts`: plugins `nidoo.kmp.library` + `nidoo.kmp.compose`, namespace `com.gekkotron.nidoo.feature.alerts`. commonMain: `:core:alerts`, `:core:source`, `:core:designsystem`, `:core:format`, `cmp.lifecycle.viewmodel.compose`, `cmp.lifecycle.runtime.compose`, Koin (bom, core, compose-viewmodel), `coil.compose`. androidMain: `media3.exoplayer`, `media3.ui`, and `:core:push` with `androidResources { enable = true }` (both temporary, removed in Task 6). androidHostTest: as Security's, plus `androidx.room.testing`. `compose.resources { packageOfResClass = "com.gekkotron.nidoo.feature.alerts.resources" }`.
- Move: `src/main/kotlin/**/presentation/*` → `src/commonMain/…/presentation/`, except `AlertTimes.kt` (→ androidMain). `src/main/kotlin/**/ui/*` → `src/androidMain/…/ui/`. `src/main/res` → `src/androidMain/res`. `src/test/**` → `src/androidHostTest/**`, except `EntityMatchTest` and `DayGroupsTest` → `src/commonTest/` (`kotlin.test`, no commas).
- Create: `presentation/NotificationPermission.kt` (`interface NotificationPermission { val off: Flow<Boolean>; fun refresh() }`, `object NoNotificationPermission`), `di/AlertsModule.kt`.
- Modify: `app/.../di/KoinBridge.kt` (entry point: `alertRepository()`, `historySync()`, `videoCache()`, `replyQueue()`; module: their factories, `factory<AlertReplies> { ReplyQueueAlertReplies(bridge.replyQueue()) }`, `factory<NotificationPermission> { PushNotificationPermission(bridge.pushStatus()) }`; `alertsModule` in `startNidooKoin`). Create `app/.../di/PushNotificationPermission.kt` (`off = status.status.map { it == PushStatus.NotificationsOff }`, `refresh = status::refresh`).
- Modify: `.github/workflows/ci.yml`: `:feature:alerts:test` → `:feature:alerts:testAndroidHostTest`.

**Interfaces:**
- Produces: `AlertsViewModel(repository: AlertRepository, clock: () -> Instant = { Clock.System.now() }, timeZoneId: String? = null)` (`kotlin.time.Instant`); `fun groupByDay(alerts: List<Alert>, timeZoneId: String?, today: LocalDay): List<DaySection>`; `DayLabel.On(val day: LocalDay)`; `RecentAlertsViewModel(repository: AlertRepository, notifications: NotificationPermission, history: HistorySync)`; `AlertDetailViewModel(repository: AlertRepository, videos: VideoCache, replies: AlertReplies, source: EntitySource)`; `val alertsModule: Module` = `viewModel { AlertsViewModel(get()) }`, `viewModelOf(::RecentAlertsViewModel)`, `viewModelOf(::AlertDetailViewModel)`.

- [ ] **Step 1: Write the new tests.** `DayGroupsTest.groupByDayUsesTheLocalZone`: an alert at `1764631800` with today `LocalDay(2025, 12, 2)` is `Today` in `"Europe/Paris"` and `Yesterday` in `"UTC"`. `KoinBridgeTest.alertViewModelsResolve`: the three ViewModels resolve from `startNidooKoin`'s modules with the stub bridge. In `AlertDetailViewModelTest`, replace the `ReplyQueue` fake with an `AlertReplies` fake. `sendReportsSent` and `sendReportsCouldNotSend` keep their event assertions.
- [ ] **Step 2: Make the moves and edits.** Presentation is on `kotlin.time` and `LocalDay`. `@HiltViewModel` and `@Inject` go, and the UI uses `koinViewModel()`. `send` = `withTimeoutOrNull(REPLY_WAIT) { replies.send(alertId, action.id, action.label) } ?: return@launch`, then the same events. Remove the Hilt bindings that existed only for these ViewModels, if any.
- [ ] **Step 3:** Run `./gradlew :feature:alerts:testAndroidHostTest :feature:alerts:compileKotlinIosSimulatorArm64 :app:testDebugUnitTest --continue`. Expected: PASS, with the old `:feature:alerts:test` count plus the new tests.
- [ ] **Step 4:** Commit `refactor(alerts): the alerts feature is KMP; ViewModels in common on Koin`.

### Task 6: The alerts UI in common

**Files:**
- Move: `feature/alerts/src/androidMain/…/ui/*` → `src/commonMain/…/ui/`, except `VideoPlayer.kt` (it becomes the Android actual).
- Create resources: `src/commonMain/composeResources/values/strings.xml` and `values-fr/strings.xml` with every feature string (plural `alerts_catch_up` as `%1$d`). Add `alerts_channel_{alarm,security,camera,energy,climate,system,misc}`, copied from `:core:push`'s `push_channel_*` (en, fr), and `alert_frigate_*` with `alert_frigate_who` and `alert_frigate_in`, copied from `:core:alerts` androidMain. Add `alert_device_save_failed` ("Couldn't save the change. Check the connection." / "Impossible d'enregistrer la modification. Vérifiez la connexion."). Move `demo_alert_*.xml` → `composeResources/drawable/`. Delete `src/androidMain/res`.
- Create: `core/alerts/src/commonMain/…/text/FrigateSentence.kt`; modify `core/alerts/src/androidMain/…/text/AlertText.kt` to use it.
- Create in the feature: `ui/AlertBody.kt` (common composable), `ui/ChannelNames.kt`, `ui/RelativeTime.kt` + `.android.kt`/`.ios.kt`, `ui/VideoPlayer.kt` (`expect`) + `VideoPlayer.android.kt` (today's Media3 code) + `VideoPlayer.ios.kt`, `ui/NotificationEnabler.kt` + actuals.
- Delete: `presentation/AlertTimes.kt`, `core/designsystem/src/androidMain/…/Now.kt` (only alerts use `rememberNow`). Drop the temporary `:core:push` and `androidResources` from the feature build.
- Modify: `.github/workflows/ci.yml`: add `:feature:alerts:iosSimulatorArm64Test` to the iOS job.
- Tests: `core/alerts/src/commonTest/…/text/FrigateSentenceTest.kt`; `feature/alerts/src/androidHostTest/…/ui/AlertBodyTest.kt` and `AlertBodyFrenchTest.kt` (`@Config(qualifiers = "fr-w411dp-h914dp")`); `src/iosTest/…/ui/RelativeTimeTest.kt`; `AlertTimesTest` becomes `RelativeTimeAndroidTest` (same assertions, against `relativeTime`). Existing UI tests: `R.string.x` lookups become the literal English text, `zone = ZoneOffset.UTC` becomes `timeZoneId = "UTC"`, and `playerContent` takes a `Path`.

**Interfaces:**
- Consumes: Task 1's `localDay`/`formatMediumDate`/`formatMediumDateTime`; Task 2's `VideoState.Ready(path)`.
- Produces: `enum class FrigateLabel(val raw: String)` (the 20 labels of today's `FRIGATE_LABELS`); `data class FrigateSentence(val label: FrigateLabel, val who: String?, val zone: String?)`; `fun frigateSentence(alert: Alert): FrigateSentence?` (null unless `loc.key == "frigate.object"` and `label` exactly matches a `raw`; blank `who`/`zone` become null); `@Composable fun alertBody(alert: Alert): String`; `@Composable fun channelName(channel: AlertChannel): String`; `internal expect fun relativeTime(then: Instant, now: Instant, locale: FormatLocale): String`; `@Composable expect fun VideoPlayer(path: okio.Path, modifier: Modifier = Modifier)`; `@Composable internal expect fun rememberTurnOnNotifications(onResult: () -> Unit): () -> Unit`; `typealias DeviceSheet = @Composable (id: String, onDismiss: () -> Unit, onLeave: () -> Unit, onSaveFailed: () -> Unit) -> Unit`; `AlertDetailSheet(…, playerContent: @Composable (Path) -> Unit = { VideoPlayer(it) }, timeZoneId: String? = null)`; `AlertRow(alert, now: kotlin.time.Instant, …)`; `RecentAlertsSection(…, now: kotlin.time.Instant, …)`.

- [ ] **Step 1: Write the failing tests.**
  - `FrigateSentenceTest`: `carWithZone` gives `FrigateSentence(CAR, null, "Driveway")`; `blankWhoIsNull`; `upperCaseLabelIsNotMatched` (`"Car"` → null); `unknownLabelIsNull` (`"fire_hydrant"`); `otherKeyIsNull` (`"jeedom.door"`); `noLocIsNull`.
  - `AlertBodyTest`/`AlertBodyFrenchTest`: a `setContent { Text(alertBody(alert)) }` per case, with the exact strings from today's `AlertTextTest` ("Car detected", "Car in Driveway", "Julien (person)", "Julien (person) in Driveway", "Server body" for each fallback; "Voiture détectée", "Camion détecté", "Voiture dans la zone Driveway", "Julien (personne)", "Julien (personne) dans la zone Driveway").
  - `AlertTextTest.labelsCoverEveryFrigateLabel`: `AlertText.FRIGATE_LABELS.keys == FrigateLabel.entries.toSet()`; the other cases are unchanged.
  - iOS `RelativeTimeTest`: 5 minutes before `now`, `en-US` contains `"5"` and `"min"`, and `fr-FR` contains `"5"` and `"min"`.
- [ ] **Step 2:** Run `./gradlew :core:alerts:testAndroidHostTest :feature:alerts:testAndroidHostTest`. Expected: compile failures.
- [ ] **Step 3: Implement.** In `alertBody`: no sentence gives `alert.body`. Without `who` or `zone` it gives the `detected` string. Otherwise the subject is `who?.let { stringResource(alert_frigate_who, it, noun.lowercase()) } ?: noun`, then `zone?.let { stringResource(alert_frigate_in, subject, it) } ?: subject`. The rows show "Just now" when `now - then < 60.seconds`, else `relativeTime(then, now, currentFormatLocale())`. Android actual: today's `DateUtils.getRelativeTimeSpanString(…, MINUTE_IN_MILLIS, FORMAT_ABBREV_RELATIVE)`. iOS actual: `NSRelativeDateTimeFormatter`, `unitsStyle = Abbreviated`, `locale = locale.toUserNSLocale()`. Day headers use `formatMediumDate(day, currentFormatLocale())`, and the sheet's time `formatMediumDateTime(alert.sentAt.epochSeconds, currentFormatLocale(), timeZoneId)`. The catch-up snackbar uses `getPluralString(Res.plurals.alerts_catch_up, count, count)`. The time is `rememberCurrentTime()`. Demo pictures are `painterResource(Res.drawable.demo_alert_*)`. iOS `VideoPlayer`: per the ruling, `UIKitViewController(factory = { AVPlayerViewController().apply { player = avPlayer } }, …)`, `LifecycleEventEffect(Lifecycle.Event.ON_STOP) { avPlayer.pause() }`, `DisposableEffect { onDispose { avPlayer.pause(); avPlayer.replaceCurrentItemWithPlayerItem(null) } }`. Android `rememberTurnOnNotifications` = designsystem's `rememberNotificationEnabler`; iOS = `remember { {} }`. `AlertDetailRoute` passes `onSaveFailed = { deviceId = null; scope.launch { snackbar.showSnackbar(getString(Res.string.alert_device_save_failed)) } }` to `deviceSheet`. `NidooNavHost`'s `deviceSheet` takes the fourth parameter and ignores it.
- [ ] **Step 4:** Run `./gradlew :core:alerts:testAndroidHostTest :feature:alerts:testAndroidHostTest :feature:alerts:compileTestKotlinIosSimulatorArm64 :core:designsystem:testAndroidHostTest :app:testDebugUnitTest --continue`. Expected: PASS, and the screenshot-render tests still pass.
- [ ] **Step 5:** Commit `feat(alerts): the alerts screen, sheet and section are common (AVPlayer on iOS)`.

### Task 7: iOS wiring, Security's section, "Set up again", decision log

**Files:**
- Modify: `shared/build.gradle.kts` (commonMain `implementation(project(":feature:alerts"))`, plus `coil.compose` if not transitive).
- Modify: `shared/src/commonMain/…/shared/ShellBackStack.kt` (`internal data object AlertsKey : NavKey`; it shows no tab bar).
- Modify: `shared/src/commonMain/…/shared/NidooApp.kt`. Add `val deviceSheet: DeviceSheet = { id, dismiss, leave, saveFailed -> EntityControlSheet(id, dismiss, onSaveFailed = saveFailed, onOpenHistory = { leave(); push(backStack, HistoryKey(HistoryTarget.Entity(it).encode())) }) }`. Add `entry<AlertsKey> { AlertsRoute(onBack = { pop(backStack, AlertsKey) }, windowInsets = ScaffoldDefaults.contentWindowInsets, deviceSheet = deviceSheet) }`. Security's entry gets `alertsSection = { RecentAlertsRoute(onOpenAll = { push(backStack, AlertsKey) }, deviceSheet = deviceSheet) }` and `alertsEffects = { RecentAlertsEffects(it) }`. Remove the "No recent-alerts section on iOS yet" comment.
- Modify: `shared/src/iosMain/…/shared/di/IosModule.kt`. Add `single { alertImageCache(nidooCachePath("alerts/image")) }`, `single { VideoCache(nidooCachePath("alerts/video"), get()) }`, `single<ImageLoader> { alertImageLoader(PlatformContext.INSTANCE, get(), get()) }`, `single { AlertsCleanup(get(), get(), get()) }`. `SetUpAgainHook` becomes `{ cleanup.run() }`, with `cleanup: AlertsCleanup = get()` resolved outside the lambda. Add `single<AlertReplies> { DirectAlertReplies(publish = { t, p -> transport.publish(t, p, qos = 1, retain = false) }, states = profiles.state, installId = profiles::installId, scope = get()) }`, with `transport: ActiveTransport` and `profiles` resolved outside, and `single<NotificationPermission> { NoNotificationPermission }`.
- Modify: `shared/src/iosMain/…/shared/MainViewController.kt`: add `alertsModule` to the modules, then `val loader = koinInject<ImageLoader>(); setSingletonImageLoaderFactory { loader }` before `NidooApp()`.
- Modify the shared test graphs: `androidHostTest/.../NidooAppTest.kt` binds `alertsModule` and an in-memory `AlertDatabase` (`Room.inMemoryDatabaseBuilder(context, AlertDatabase::class.java).allowMainThreadQueries()`), `AlertRepository`, `HistorySync(emptyFlow(), get())`, `VideoCache(<temp dir>, <failing MediaSource>)`, `AlertReplies { _, _, _ -> ReplyOutcome.SENT }` and `NoNotificationPermission`. `iosTest/.../di/IosModuleTest.kt`: also start `alertsModule`.
- Modify: `docs/superpowers/specs/2026-11-19-ios-compose-multiplatform-design.md`: add a decision-log bullet "**2026-12-02, Phase 6D (In-app alerts).**", the rulings above in prose.

- [ ] **Step 1: Write the failing tests.**
  - `NidooAppTest.securityShowsRecentAlertsAndSeeAllOpensAlerts`: seed `DemoAlerts.all(now)` and open the Security tab. `"demo-security"`'s row (`testTag("alert-demo-security")`) exists. Tapping "See all" shows the "Alerts" title and the `alert-demo-camera` row. Back returns to Security.
  - `NidooAppTest.aRowOpensTheDetailSheet`: tap `alert-demo-security`, and the sheet shows its title and the channel chip "Security".
  - `IosModuleTest.alertScreensResolve` (CI only): `get<ImageLoader>()`, `get<AlertsCleanup>()`, `get<AlertReplies>()`, `get<NotificationPermission>()` and `get<SetUpAgainHook>()` resolve.
  - Run `./gradlew :shared:testAndroidHostTest`. Expected: FAIL (no section on the shared shell).
- [ ] **Step 2:** Implement the files above.
- [ ] **Step 3:** Run `./gradlew check -x :app:lintDebug --continue`, `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 :shared:compileTestKotlinIosSimulatorArm64`, then `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' build`. Expected: all PASS, and `git diff --exit-code core/alerts/schemas` exits 0. If the link fails on AVKit, add `AVKit.framework` to `iosApp/project.yml`'s dependencies and regenerate with XcodeGen.
- [ ] **Step 4:** Commit `feat(ios): alerts screen, detail sheet and Security's recent alerts on iOS`, then commit the decision log as `docs: iOS phase 6D decision log`.

## After the tasks

Push the branch and open the PR "iOS phase 6D: In-app alerts" against `master`. Its body lists the iPhone checks:
- With the demo, Security shows recent alerts, "See all" opens the list, and a row opens the sheet with its picture.
- On the real house, a Frigate alert shows its snapshot, and its clip downloads, plays with sound and stops when you leave the app.
- An action button says "Sent", and the hub sees the reply on `nidoo/push/responses`.
- "Set up again", then set up the house again: the list fills only from the new history.
- Both checks again in French.

Watch CI and fix what's red. Merge only when the user asks. Then update the `ios-compose-multiplatform` memory (6D = PR #…, next 6E).
