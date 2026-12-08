# History entry points: design

Date: 2026-12-08 · Author: Gekkotron · Card: nidoo-app T-356

## Intent

History is too hidden: in a control sheet it is a plain "History" text button at the very bottom, under
every control and styled like "Customize", so a climate sheet has to be scrolled to find it. The water
heater has no way in at all. The owner picked option B on the card: a History button beside the sheet
title, plus a small last-24-hours curve in the sheet that opens the full chart.

## Goals

1. The water heater has history: its tank temperature, which the hub already records
   (`nidoo-core` `history::num_of`, `StateValue::WaterHeater(w) => w.current`).
2. In every sheet whose entity has history (Home control sheet, the dashboard/alert `EntityControlSheet`,
   the Security sensor sheet), a chart-icon History button sits beside the title, visible without scrolling.
3. Under the title, a tappable 24 h mini curve of the entity's reading. Tapping it opens the full chart.

## Non-goals

- No History page of its own (option C), no card sparklines on Home.
- Energy detail rows keep their per-row History button.
- No new history kinds beyond the water heater (covers and lights are recorded by the hub but not
  charted by the app; a later card).

## Anti-goals

- No History button or curve when the history service is not configured, or the entity has no history
  (today's `hasHistory` / `onOpenHistory != null` rule).
- A failed or empty fetch must not leave an empty box or an error in the sheet: the curve just goes away.
- The sheet must not jump around while it loads more than once: a fixed-height placeholder shows while loading.

## Approaches (picked: B)

- A. Header button only: cheapest, fixes "hidden", shows nothing of the data.
- **B. A + a 24 h mini curve (picked).** The trend is visible before any tap; one 24 h series fetch per
  sheet opened, cached 1 min by `HttpHistoryClient`.
- C. A + a History page in Home's top bar: most discoverable, a new screen and navigation on both hosts.

## Design

- `:core:history` `HistoryRefs.of`: `Kind.WATER_HEATER` → `HistoryRef(uniqueId)`.
- `:core:history` `HistoryTrend` (new): `suspend fun HistoryClient.trend24h(entity: Entity): HistoryTrend?`
  fetches `HistoryRange.H24` for the entity's ref. Null when there is no ref, the answer is not `Ok`, or
  fewer than two points. Binary sensors chart as steps, using each bucket's max ("was active at any
  point"), as the History screen does.
- `:core:designsystem` (new, common Canvas, no Vico): `Sparkline(values, color, step)` (pure geometry in
  `sparklinePoints`, unit-tested), `HistoryTrendStrip` (label, sparkline, placeholder while loading,
  clickable) and `HistoryIconButton` (the existing `NidooGlyph.TREND`, 48 dp touch target, label passed in).
- Sheets take a `loadTrend: (suspend () -> HistoryTrend?)?`; the composable runs it with `produceState`
  keyed on the entity id. The ViewModels that own the sheets (`HomeViewModel`, `CustomizeViewModel`,
  `SecurityViewModel`) each gain `suspend fun trend(id)`, reading the entity from the source.
- The bottom History text button is removed from both sheets; both header button and curve call the
  existing `onOpenHistory` (which also dismisses the sheet).

## Left to the builder

Exact strip height and spacing (keep 48 dp touch targets), colours from theme tokens.
