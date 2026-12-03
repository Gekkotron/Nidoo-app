# Widget Connections Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A widget tile keeps its last value when a refresh hears nothing, and a tap is sent straight from the tap (job as fallback) and never waits behind a refresh.

**Architecture:** `TileMapper` keeps the previous value on an unknown state. `HeadlessEntities.send` gains optional time limits and two new results (`NotSent`, `Sent`) built around one atomic point of no return, and cancels a running refresh. A new `TapSender` runs the direct try from Glance's `SendCallback` and falls back to the existing `WidgetCommandWorker` only on `NotSent`.

**Tech Stack:** Kotlin, coroutines, Glance app widgets, WorkManager, JUnit4 + `kotlinx-coroutines-test`.

**Spec:** `docs/superpowers/specs/2026-12-02-widget-connections-design.md`

## Global Constraints

- Branch `feat/widget-connections`. Commit as Gekkotron on every commit: `git -c user.name=Gekkotron -c user.email=60887050+Gekkotron@users.noreply.github.com commit …`, message ending with `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>`. Never write the owner's real name anywhere.
- A command is never sent twice: once the publish is claimed, the worker fallback is never used.
- An old value is never shown as current: `updatedAt` is only moved by a live, non-stale state.
- A cancelled refresh changes nothing in the snapshot.
- The coded (alarm) path through `WidgetCodeActivity` is not changed.
- `StateStore` and the app's own screens are not changed.
- Direct-try limits: `sendBy = 5.seconds`, `total = 8.seconds`.
- No emulator. The attached phone (`adb devices`) may be used. No Docker.
- Tests: `./gradlew :feature:widget:testDebugUnitTest` and `./gradlew :app:testDebugUnitTest` (add `--tests '<class>'` to narrow).

## Review Focus

1. Deadline and publish race on real threads (`Dispatchers.IO`): the timeout fires as the session reaches the publish. Expected: exactly one of "published" or `NotSent`, never both. Pinned in Task 3 (`a_claimed_send_is_never_reported_not_sent`).
2. Tap on a tile while the app is in the foreground and connected (live source). Expected: sent on the live source at once, limits ignored, no new connection. Pinned in Task 3.
3. Two taps in quick succession on the same tile. Expected: both run, in order, and the second never cancels the first. Pinned in Task 4.
4. A refresh preempted again and again by taps. Expected: snapshot untouched each time, link never set to OFFLINE, and the refresh is retried. Pinned in Tasks 4 and 5.
5. First-ever refresh with an unknown state (no previous tile), and a tile whose previous value is itself `None`. Expected: "—", no crash. Pinned in Task 1.

---

### Task 1: Keep the last value on an unknown state

**Files:**
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/TileMapper.kt` (the `value =` line in `map`)
- Test: `feature/widget/src/test/kotlin/com/gekkotron/nidoo/feature/widget/TileMapperTest.kt`

**Interfaces:**
- Produces: `TileMapper.map` signature unchanged.

- [ ] **Step 1: Write the failing tests** (reuse the file's `entity(...)` helper; `previous` is a `TileSnapshot` with `value = TileValue.Measure(21.5, "°C")`, `updatedAt = 500L`)

```kotlin
@Test fun unknown_state_keeps_the_previous_value_and_time() {
    val tile = TileMapper.map(sensor, EntityState("t", StateValue.Unknown), previous, historyEnabled = false, complete = true)!!
    assertEquals(TileValue.Measure(21.5, "°C"), tile.value)
    assertEquals(500L, tile.updatedAt)
}
@Test fun missing_state_keeps_the_previous_value() {
    assertEquals(TileValue.Measure(21.5, "°C"), TileMapper.map(sensor, null, previous, false, true)!!.value)
}
@Test fun unsupported_state_still_shows_none() {
    assertEquals(TileValue.None, TileMapper.map(sensor, EntityState("t", StateValue.Unsupported), previous, false, true)!!.value)
}
@Test fun idle_media_player_still_shows_none_over_a_previous_title() { /* previous Media("Song", true), state MediaPlayer idle -> None */ }
@Test fun unknown_state_with_a_none_previous_is_none() { /* previous.value = None -> None */ }
@Test fun availability_comes_from_the_new_state_when_the_value_is_kept() {
    val tile = TileMapper.map(sensor, EntityState("t", StateValue.Unknown, available = false), previous, false, true)!!
    assertEquals(false, tile.available); assertEquals(TileValue.Measure(21.5, "°C"), tile.value)
}
```

The existing `unknown_state_is_none_and_entity_name_is_used` (no previous) must keep passing.

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :feature:widget:testDebugUnitTest --tests '*TileMapperTest'`
Expected: the two "keeps" tests and the availability test FAIL with `expected:<Measure…> but was:<None>`.

- [ ] **Step 3: Implement in `TileMapper.map`**

Rule: when `state == null` or `state.value == StateValue.Unknown`, use `previous?.value ?: TileValue.None`; otherwise `valueOf(entity, state.value)` as today. Update the KDoc on `map` to say so and why (a settled short session resets a non-retained state to unknown).

- [ ] **Step 4: Run and see them pass**

Run: `./gradlew :feature:widget:testDebugUnitTest --tests '*TileMapperTest' --tests '*WidgetRefresherTest'`
Expected: PASS.

- [ ] **Step 5: Commit** — `fix(widget): keep a tile's last value when a refresh hears nothing`

---

### Task 2: New result and limit types

**Files:**
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/WidgetEntities.kt`
- Modify (compile only): every `WidgetEntities` implementer and fake: `app/.../connection/HeadlessEntities.kt`, `feature/widget/src/test/.../testing/Fakes.kt`, `WidgetRefresherTest.kt`, `ConfigViewModelTest.kt`, `WidgetCommandWorkerTest.kt`, `TestWidgetApp.kt`, `feature/controls/src/test/…` fakes. Every exhaustive `when` over `SendResult` / `RefreshResult` (`WidgetRefresher.kt`, `feature/controls/.../ControlsSession.kt`).

**Interfaces:**
- Produces:

```kotlin
/** Time limits of a direct try from a tap. [sendBy]: publish claimed by then, else NotSent. [total]: the whole try. */
data class SendLimits(val sendBy: Duration, val total: Duration) {
    companion object { val TAP = SendLimits(sendBy = 5.seconds, total = 8.seconds) }
}

sealed interface SendResult {
    // existing: Confirmed, NotConfirmed, Failed
    /** Gave up before publishing: nothing went out, so sending again is safe. Only returned when limits were given. */
    data object NotSent : SendResult
    /** Published, but the limits ran out before the confirmation. Never send again. Only returned when limits were given. */
    data object Sent : SendResult
}

sealed interface RefreshResult {
    // existing: Ok, Failed
    /** A tap took the session over: nothing was learned, change nothing. */
    data object Preempted : RefreshResult
}

interface WidgetEntities {
    suspend fun send(id: String, command: Command, limits: SendLimits? = null): SendResult
}
```

- [ ] **Step 1: Add the types and the `limits` parameter** as above. In every implementer and fake, add the parameter and ignore it for now. In each exhaustive `when`, add branches that keep today's behaviour: `NotSent` and `Sent` → same as `NotConfirmed`; `Preempted` → same as doing nothing (in `ControlsSession`, treat as its existing failure branch).

- [ ] **Step 2: Verify everything still compiles and passes**

Run: `./gradlew :feature:widget:testDebugUnitTest :feature:controls:testDebugUnitTest :app:compileDebugUnitTestKotlin`
Expected: BUILD SUCCESSFUL, no test changes.

- [ ] **Step 3: Commit** — `refactor(widget): result types for a direct send and a preempted refresh`

---

### Task 3: `HeadlessEntities.send` honours the limits

**Files:**
- Modify: `app/src/main/kotlin/com/gekkotron/nidoo/connection/HeadlessEntities.kt` (`send`, `sendOn`, constructor)
- Test: `app/src/test/kotlin/com/gekkotron/nidoo/connection/HeadlessEntitiesTest.kt`

**Interfaces:**
- Consumes: `SendLimits`, `SendResult.NotSent`, `SendResult.Sent` (Task 2).
- Produces: `HeadlessEntities(..., log: (String) -> Unit = {})` as a new last-but-`context` constructor parameter; `send(id, command, limits)` with the semantics below.

- [ ] **Step 1: Write the failing tests** (use the file's `harness(connect = …)`; a "silent" connect never sets `LinkState.Connected`; `nonRetainedHarness(echo = false)` already gives a session that publishes and hears nothing back)

```kotlin
@Test fun a_limited_send_that_cannot_connect_in_time_is_not_sent() = runTest {
    val h = harness(connect = { /* never connects */ })
    assertEquals(SendResult.NotSent, h.entities.send(switchId, Command.TurnOn, SendLimits(5.seconds, 8.seconds)))
    assertTrue(h.transports.single().closed)
    assertTrue(h.transports.single().fake.published.isEmpty())
    assertEquals(5_000, currentTime)
}
@Test fun a_limited_send_to_an_entity_not_seen_by_the_deadline_is_not_sent() = runTest { /* connected, no config retained, no cache -> NotSent at 5 s */ }
@Test fun a_limited_send_that_published_without_an_echo_in_time_is_sent() = runTest {
    val h = nonRetainedHarness(echo = false)
    assertEquals(SendResult.Sent, h.entities.send(switchId, Command.TurnOn, SendLimits(5.seconds, 6.seconds)))
    assertEquals(1, h.transports.single().fake.published.size)
}
@Test fun a_limited_send_with_an_echo_is_confirmed() = runTest { /* nonRetainedHarness(echo = true) -> Confirmed */ }
@Test fun rejected_credentials_stay_auth_failed_under_limits() = runTest { /* Failed(AUTH_FAILED), not NotSent */ }
@Test fun an_unlimited_send_behaves_as_before() = runTest { /* silent broker -> Failed(OFFLINE) after 10 s; unknown entity -> NotConfirmed */ }
@Test fun a_live_source_ignores_the_limits() = runTest { /* harness(live = FakeSource) -> Confirmed, h.transports is empty */ }
@Test fun a_claimed_send_is_never_reported_not_sent() = runTest {
    // Session reaches the publish exactly at sendBy: the result is Sent or Confirmed and published.size == 1, or NotSent and published is empty. Never NotSent with a publish.
}
```

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*HeadlessEntitiesTest'`
Expected: the `not_sent` and `is_sent` tests FAIL (they get `Failed(OFFLINE)` / `NotConfirmed`).

- [ ] **Step 3: Implement**

The point of no return is one atomic claim taken just before `source.send(...)` in `sendOn`. With `limits == null` nothing changes. With limits, in the headless path:

```kotlin
private enum class Phase { WAITING, SENDING, ABANDONED }

// in send(), headless path, limits != null:
coroutineScope {
    val phase = AtomicReference(Phase.WAITING)
    val claimed = CompletableDeferred<Unit>()
    val work = async {
        session(save = true) { source, history ->
            // wait for the entity as today, then subscribeStatesNow()
            sendOn(source, id, command, history, claim = {
                phase.compareAndSet(Phase.WAITING, Phase.SENDING).also { if (it) claimed.complete(Unit) }
            })
        }
    }
    val early = withTimeoutOrNull(limits.sendBy) { select<Unit> { work.onJoin {}; claimed.onAwait {} } }
    if (early == null && phase.compareAndSet(Phase.WAITING, Phase.ABANDONED)) {
        work.cancelAndJoin()
        return@coroutineScope SendResult.NotSent
    }
    val done = withTimeoutOrNull(limits.total - limits.sendBy) { work.await() }
    if (done == null) { work.cancelAndJoin(); return@coroutineScope SendResult.Sent }
    // map Session -> SendResult as today, except:
    // Failed(OFFLINE) while phase is still WAITING -> NotSent; after SENDING -> NotConfirmed.
}
```

`sendOn` takes `claim: () -> Boolean = { true }` and returns `SendResult.NotSent` without calling `source.send` when the claim is refused. The wait for the entity under limits uses the existing `waitBudget`; the deadline, not that wait, is what ends it. The live path (`live() != null`) calls `sendOn` with no claim and ignores the limits.

Timing log: one `TimeSource.Monotonic.markNow()` at the top of `send`, then `log("widget send $id: connected +${ms}ms")`, `"published +…"`, `"confirmed +…"` / `"not sent +…"` / `"sent, unconfirmed +…"`. Not asserted in tests.

- [ ] **Step 4: Run and see them pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*HeadlessEntitiesTest'`
Expected: PASS, including every pre-existing test.

- [ ] **Step 5: Commit** — `feat(widget): a time-limited send that says whether anything went out`

---

### Task 4: A send preempts a running refresh

**Files:**
- Modify: `app/src/main/kotlin/com/gekkotron/nidoo/connection/HeadlessEntities.kt` (`refresh`, `send`)
- Test: `app/src/test/kotlin/com/gekkotron/nidoo/connection/HeadlessEntitiesTest.kt`

**Interfaces:**
- Consumes: `RefreshResult.Preempted` (Task 2).
- Produces: `refresh` returns `RefreshResult.Preempted` when a `send` cancelled it; it still throws `CancellationException` when its own caller is cancelled.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun a_send_preempts_a_running_refresh() = runTest {
    val h = nonRetainedHarness(echo = true)           // refresh takes seconds to settle
    val refresh = async { h.entities.refresh(setOf(switchId)) }
    runCurrent()                                       // refresh holds the session
    val send = async { h.entities.send(switchId, Command.TurnOn) }
    assertEquals(RefreshResult.Preempted, refresh.await())
    assertTrue(send.await() is SendResult.Confirmed)
    assertEquals(listOf(true), h.closedBeforeNext)     // the refresh's connection closed before the send's opened
}
@Test fun a_preempted_refresh_never_saves_the_cache() = runTest { /* h.cache.saves == 0 */ }
@Test fun a_send_never_preempts_another_send() = runTest {
    // two sends in a row: both Confirmed, 2 transports, published in call order
}
@Test fun cancelling_the_caller_of_refresh_still_cancels() = runTest {
    val job = launch { h.entities.refresh(setOf(switchId)) }; runCurrent(); job.cancelAndJoin(); assertTrue(job.isCancelled)
}
```

`sessions_never_overlap` (two refreshes) must keep passing.

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*HeadlessEntitiesTest'`
Expected: `a_send_preempts_a_running_refresh` FAILS (the refresh returns `Ok` and the send waits).

- [ ] **Step 3: Implement**

Keep the running headless refresh's `Job` in a `@Volatile private var refreshing: Job?`, set while its session runs and cleared in `finally`. The headless path of `send` calls `refreshing?.cancel()` before it asks for the mutex. In `refresh`, run the session as a child (`async`) and turn its cancellation into `Preempted` only when the caller itself is still active:

```kotlin
try { job.await() } catch (e: CancellationException) { currentCoroutineContext().ensureActive(); RefreshResult.Preempted }
```

The existing `finally` in `session` (close under `NonCancellable`, inside the mutex) already guarantees the old connection is closed before the next session opens. The live path of `refresh` and `catalog` are untouched.

- [ ] **Step 4: Run and see them pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*HeadlessEntitiesTest'`
Expected: PASS.

- [ ] **Step 5: Commit** — `feat(widget): a tap takes the session over from a running refresh`

---

### Task 5: Refresher outcomes and the refresh retry

**Files:**
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/WidgetRefresher.kt`
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/work/WidgetWorkers.kt` (`WidgetRefreshWorker.doWork`)
- Test: `feature/widget/src/test/kotlin/com/gekkotron/nidoo/feature/widget/WidgetRefresherTest.kt`

**Interfaces:**
- Consumes: Task 2 types.
- Produces:

```kotlin
/** What a send left behind. DONE: the tile is settled (confirmed or failed). NOT_SENT: nothing went out, the tile is still pending. UNSETTLED: published, the tile is still pending. */
enum class SendOutcome { DONE, NOT_SENT, UNSETTLED }

class WidgetRefresher {
    /** False when a tap preempted it: nothing changed, run it again later. */
    suspend fun refresh(): Boolean
    suspend fun send(id: String, command: WidgetCommand, code: String?, limits: SendLimits? = null): SendOutcome
}
```

- [ ] **Step 1: Write the failing tests** (extend `FakeEntities.send` to record the `limits` it was given)

```kotlin
@Test fun a_preempted_refresh_changes_nothing_and_reports_false() = runTest {
    snaps.update { WidgetSnapshot(mapOf("s" to kettleTile), LinkStatus.FRESH, lastFresh = 7) }
    assertFalse(refresher(FakeEntities(RefreshResult.Preempted)).refresh())
    assertEquals(WidgetSnapshot(mapOf("s" to kettleTile), LinkStatus.FRESH, lastFresh = 7), snaps.flow.value)
}
@Test fun refresh_ok_and_failed_report_true() = runTest { /* both true */ }
@Test fun not_sent_leaves_the_tile_pending() = runTest {
    // send = { SendResult.NotSent } -> SendOutcome.NOT_SENT, tile status PENDING, link unchanged
}
@Test fun sent_leaves_the_tile_pending() = runTest { /* SendResult.Sent -> UNSETTLED, PENDING */ }
@Test fun confirmed_not_confirmed_and_failed_are_done() = runTest { /* DONE x3, statuses as today */ }
@Test fun send_passes_the_limits_through() = runTest { /* fake saw SendLimits.TAP */ }
```

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :feature:widget:testDebugUnitTest --tests '*WidgetRefresherTest'`
Expected: compile errors on `SendOutcome` and the `Boolean` return.

- [ ] **Step 3: Implement.** `refresh` returns `false` on `Preempted` without touching the snapshot or redrawing. `send` maps `NotSent` → `NOT_SENT` and `Sent` → `UNSETTLED` with no snapshot change after `markPending`; the rest → `DONE` as today. `WidgetRefreshWorker.doWork` returns `Result.retry()` when `refresh()` is false, else `Result.success()`; update its KDoc. `WidgetCommandWorker` ignores the outcome (it passes no limits).

- [ ] **Step 4: Run and see them pass**

Run: `./gradlew :feature:widget:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit** — `feat(widget): the refresher reports what a send left behind`

---

### Task 6: `TapSender` and the wiring

**Files:**
- Create: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/TapSender.kt`
- Create: `feature/widget/src/test/kotlin/com/gekkotron/nidoo/feature/widget/TapSenderTest.kt`
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/WidgetComponent.kt` (add `val tapSender: TapSender`)
- Modify: `feature/widget/src/main/kotlin/com/gekkotron/nidoo/feature/widget/ui/NidooWidget.kt` (`SendCallback.onAction` and its KDoc)
- Modify: `app/src/main/kotlin/com/gekkotron/nidoo/di/WidgetModule.kt` (provide `TapSender`, pass it to `WidgetComponent`, pass `log = { Log.d("NidooWidget", it) }` to `HeadlessEntities` and `TapSender`)
- Modify (compile only): `feature/widget/src/test/.../testing/TestWidgetApp.kt` and any other place that builds a `WidgetComponent`

**Interfaces:**
- Consumes: `WidgetRefresher.markPending`, `WidgetRefresher.send(..., limits): SendOutcome`, `WidgetScheduler.send`, `WidgetScheduler.refreshNow`, `SendLimits.TAP`.
- Produces:

```kotlin
/** A tap sent from the tap itself; the background job only takes over when nothing went out (spec 2026-12-02 §2). */
class TapSender(
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetScheduler,
    private val limits: SendLimits = SendLimits.TAP,
    private val log: (String) -> Unit = {},
) {
    suspend fun tap(id: String, command: WidgetCommand)
}
```

- [ ] **Step 1: Write the failing tests** (a recording `WidgetScheduler` fake with `sent: List<Triple<String, WidgetCommand, String?>>` and `refreshes: Int`; a `WidgetRefresher` over the `FakeEntities` of `WidgetRefresherTest`, moved to `testing/Fakes.kt` if it is not shared yet)

```kotlin
@Test fun a_tap_marks_pending_before_sending() = runTest { /* inside FakeEntities.send, the tile is already PENDING */ }
@Test fun a_confirmed_tap_never_touches_the_scheduler() = runTest { /* sent empty, refreshes == 0 */ }
@Test fun a_tap_that_was_not_sent_falls_back_to_the_job_exactly_once() = runTest {
    // SendResult.NotSent -> scheduler.sent == listOf(Triple("s", WidgetCommand.TurnOn, null)), refreshes == 0
}
@Test fun a_tap_that_was_sent_but_not_confirmed_queues_a_refresh_and_no_job() = runTest {
    // SendResult.Sent -> scheduler.sent is empty, refreshes == 1, tile still PENDING
}
@Test fun a_failed_tap_does_not_fall_back() = runTest { /* NotConfirmed and Failed(AUTH_FAILED): sent empty, tile FAILED */ }
@Test fun a_tap_sends_with_the_tap_limits() = runTest { /* fake saw SendLimits.TAP */ }
```

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :feature:widget:testDebugUnitTest --tests '*TapSenderTest'`
Expected: compile error, `TapSender` not defined.

- [ ] **Step 3: Implement `TapSender.tap`**: `markPending(id)`, then `refresher.send(id, command, code = null, limits)`; `NOT_SENT` → `scheduler.send(id, command, code = null)`; `UNSETTLED` → `scheduler.refreshNow()`; `DONE` → nothing. Log one line per tap: `"widget tap $id: $outcome in ${ms}ms"`.

- [ ] **Step 4: Wire it.** `SendCallback.onAction` becomes `context.widgetComponent.tapSender.tap(id, command)`. `WidgetCodeActivity` is left as is.

- [ ] **Step 5: Run everything**

Run: `./gradlew :feature:widget:testDebugUnitTest :feature:controls:testDebugUnitTest :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 6: Commit** — `feat(widget): send a tap straight from the tap, job as fallback`

---

### Task 7: Check on the phone

**Files:** none (a note in the PR description).

- [ ] **Step 1: Install** — `./gradlew :app:installDebug` on the attached phone (`adb devices` lists it; do not boot an emulator).
- [ ] **Step 2: Taps.** Swipe the app away, wait a minute, tap a button tile five times a few seconds apart while running `adb logcat -s NidooWidget`. Record the `connected`, `published` and total times. Expected: each tap logs `DONE`, no tap takes the fallback on a good network, and `published` is well under 5 000 ms.
- [ ] **Step 3: The broadcast window.** In the same log, confirm no tap is cut off between `published` and the tap's final line. If one is, lower `SendLimits.TAP.total` below the observed cut-off and say so in the PR.
- [ ] **Step 4: Values.** With the app closed, leave a non-retained sensor tile through two refreshes (refresh button twice, a minute apart). Expected: the value stays, never "—".
- [ ] **Step 5: Fallback.** Airplane mode on, tap a tile. Expected: "…", then the job takes over and the tile shows "!" after 30 s, as today.
- [ ] **Step 6: Report** the numbers and anything that differed.
