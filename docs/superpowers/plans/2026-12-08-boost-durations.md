# Longer boosts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The boost sheet offers 1 h · 1 h 30 · 2 h · 3 h · Custom, where Custom is a 30 min − / + control from 30 min to 12 h.

**Architecture:** The rules (presets, bounds, step, reopen choice, label shape) go in one pure `BoostDurations` object in `presentation/`, tested in `commonTest`. `BoostSheet` in `ui/ClimatBanner.kt` only draws them, and the Compose tests check the drawing.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, CMP string resources, Robolectric Compose tests (`androidHostTest`).

**Spec:** `docs/superpowers/specs/2026-12-08-boost-durations-design.md`

## Global Constraints

- Presets `60, 90, 120, 180` min; custom range `30..720` in steps of `30`; custom starts at `240`; reopen snaps to a preset within `15` min.
- Labels: `30 min`, `N h`, `N h 30`, the same in en and fr; chip `Custom` / `Personnalisé`; control labels `Shorter` / `Plus court`, `Longer` / `Plus long`.
- 1 h is the default. The payload is unchanged: `{"setpoint": v, "minutes": n}`.

## Review Focus

- A boost reopened with its time already elapsed or nearly so (`remaining <= 0`) → Custom at 30 min, no crash (Task 1 test `reopenClampsShortAndLong`).
- A boost started elsewhere for more than 12 h (web or MCP) → Custom at 12 h (same test).
- Leaving Custom for a preset and coming back keeps the custom value (Task 2 test `customValueSurvivesPresetDetour`).
- The two − / + pairs on one sheet must not share accessibility labels (Task 2 uses `Shorter`/`Longer`).
- The end-time line follows the custom value (Task 2 test `customUpdatesEndLine`).

---

### Task 1: `BoostDurations` rules

**Files:**
- Create: `feature/home/src/commonMain/kotlin/com/gekkotron/nidoo/feature/home/presentation/BoostDurations.kt`
- Test: `feature/home/src/commonTest/kotlin/com/gekkotron/nidoo/feature/home/presentation/BoostDurationsTest.kt`

**Interfaces:**
- Produces:
  - `object BoostDurations { val PRESETS: List<Int>; const val MIN = 30; const val MAX = 720; const val STEP = 30; const val CUSTOM_START = 240 }`
  - `data class BoostChoice(val minutes: Int, val custom: Boolean)`
  - `fun BoostDurations.reopen(remainingMin: Long): BoostChoice`
  - `fun BoostDurations.step(minutes: Int, delta: Int): Int` (clamped to `MIN..MAX`)
  - `sealed interface DurationLabel { Minutes(n), Hours(h), HoursHalf(h) }` and `fun BoostDurations.label(minutes: Int): DurationLabel`

- [ ] **Step 1: Write the failing tests**
  - `reopenSnapsToNearPreset`: `reopen(85) == BoostChoice(90, false)`, `reopen(195) == BoostChoice(180, false)`, `reopen(60) == BoostChoice(60, false)`
  - `reopenFallsBackToCustom`: `reopen(250) == BoostChoice(240, true)`, `reopen(200) == BoostChoice(210, true)`
  - `reopenClampsShortAndLong`: `reopen(-3) == BoostChoice(30, true)`, `reopen(5) == BoostChoice(30, true)`, `reopen(900) == BoostChoice(720, true)`
  - `stepClamps`: `step(30, -30) == 30`, `step(720, 30) == 720`, `step(240, 30) == 270`
  - `labels`: `label(30) == Minutes(30)`, `label(60) == Hours(1)`, `label(90) == HoursHalf(1)`, `label(270) == HoursHalf(4)`, `label(720) == Hours(12)`
- [ ] **Step 2:** `./gradlew :feature:home:testAndroidHostTest --tests '*BoostDurationsTest'` → compile failure.
- [ ] **Step 3: Implement.** Reopen: nearest preset by absolute difference. If it is within 15 min, that preset. Otherwise Custom at `((remaining + 15) / 30) * 30`, clamped to `MIN..MAX`.
- [ ] **Step 4:** the same command → PASS.

### Task 2: the sheet draws presets and Custom

**Files:**
- Modify: `feature/home/src/commonMain/kotlin/com/gekkotron/nidoo/feature/home/ui/ClimatBanner.kt` (drop `BOOST_DURATIONS` and `nearestDuration`; the duration `FlowRow`)
- Modify: `feature/home/src/commonMain/composeResources/values/strings.xml`, `values-fr/strings.xml`: replace `climat_duration_60/90/120` with `climat_duration_min` (`%1$d min`), `climat_duration_h` (`%1$d h`), `climat_duration_h_half` (`%1$d h 30`), `climat_duration_custom`, `climat_duration_shorter`, `climat_duration_longer`
- Test: `feature/home/src/androidHostTest/.../ui/ClimatBannerUiTest.kt`, `StringParityTest.kt` (the required list)

**Interfaces:**
- Consumes: everything Task 1 produces.

- [ ] **Step 1: Write the failing tests** in `ClimatBannerUiTest` (the existing tests stay as they are):
  - `sheetOffersThreeHours`: click `3 h`, then `Start boost` → `starts == [20.0 to 180]`
  - `sheetCustomStartsAtFourHoursAndSteps`: click `Custom` → `4 h` exists; click `Longer` → `4 h 30`; start → `[20.0 to 270]`
  - `sheetCustomStopsAtThirtyMinutes`: Custom, click `Shorter` 7 times → `30 min` shown, `Shorter` disabled
  - `customValueSurvivesPresetDetour`: Custom, `Longer`, click `2 h`, click `Custom` → `4 h 30` shown
  - `customUpdatesEndLine`: Custom → the line contains the clock of `now + 240 min`
  - `sheetWithLongLiveBoostOpensOnCustom`: boost until `now + 250 * 60` → `Custom` selected, `4 h` shown, `Update` → `[23.0 to 240]`
  - `StringParityTest`: the new names replace the three old ones.
- [ ] **Step 2:** `./gradlew :feature:home:testAndroidHostTest --tests '*ClimatBannerUiTest' --tests '*StringParityTest'` → FAIL.
- [ ] **Step 3: Implement.** State is `minutes: Int`, `custom: Boolean` and `customMinutes: Int` (starts at `CUSTOM_START`, or at the reopen value when the reopen choice is Custom). The chips are the presets plus `Custom`. While Custom is selected, a row `− <label> +` sits under the chips, like the temperature control, with the bounds disabling the buttons.
- [ ] **Step 4:** the same command → PASS, then all of `:feature:home:testAndroidHostTest` → PASS.
- [ ] **Step 5: Commit** both tasks with the specs (as Gekkotron).
