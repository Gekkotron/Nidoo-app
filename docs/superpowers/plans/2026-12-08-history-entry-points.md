# History entry points: plan

Spec: `docs/superpowers/specs/2026-12-08-history-entry-points-design.md` (card T-356, option B).

1. **Water heater history** (`:core:history`). Test: `HistoryRefsTest` water heater case. Code: `HistoryRefs.of`
   adds `Kind.WATER_HEATER`. `HistoryViewModelTest` checks the History screen opens one with its live tank temperature.
2. **24 h trend** (`:core:history`). Test: `HistoryTrendTest` (means, binary steps from bucket max, null cases).
   Code: `HistoryTrend` + `HistoryClient.trend24h(entity)`.
3. **Design system** (`:core:designsystem`). Tests: `SparklineGeometryTest` (common), `HistoryTrendStripTest`
   (Robolectric). Code: `sparklinePoints`, `Sparkline`, `HistoryTrendStrip` (placeholder → curve or nothing),
   `HistoryIconButton` (`NidooGlyph.TREND`).
4. **ViewModels**. Tests: `trend()` in `HomeViewModelTest`, `CustomizeViewModelTest`, `SecurityViewModelTest`.
   Code: `suspend fun trend(id)` on the three.
5. **Sheets**. Tests: `HomeScreenTest` (button beside the title, curve opens History, none without history),
   `SecurityScreenTest` (same for the sensor sheet). Code: `ControlSheet` and `SensorSheet` header row + strip,
   bottom History button removed; `loadTrend` passed through `HomeScreen`/`HomeRoute`, `EntityControlSheet`,
   `SecurityScreen`/`SecurityRoute`. Strings in English and French.
6. **Verify**: `:core:history:jvmTest`, `:core:designsystem:testAndroidHostTest`, `:feature:history|home|security:testAndroidHostTest`,
   `:app:assembleDebug`; screenshot on the connected phone if the build installs.
