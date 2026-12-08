# Longer boosts: 3 h and a custom length (T-320)

A short design. It changes §2 goal 2, §5.3 and §6.4 of `2026-11-08-climat-room-boost-design.md`.

## Why

The boost sheet only offers 1 h, 1 h 30 and 2 h. The user wants longer boosts, for example to cool a room for a whole evening.

## Goals

- Duration chips: **1 h · 1 h 30 · 2 h · 3 h · Custom** (user's call).
- **Custom** shows a **− / + control in 30 min steps** (user's call), from **30 min to 12 h** (my call: a boost longer than half a day is really a schedule change).
- 1 h stays the default.

## Non-goals

- No hub change: the hub already holds any `minutes > 0` (`OverrideRequest::into_override`).
- No end-time picker ("until 23:00"). It was option B and was not chosen.

## Approaches

- **A, chosen by the user:** the Custom chip shows a − / + duration control under the chips, like the temperature control above it. The line "Room at 22° until 18:30" already shows the end time live.
- **B:** the Custom chip opens the Material 3 clock picker ("until when?"). It opens a dialog over the sheet, and a time earlier than now has to mean tomorrow.
- Dropped: a slider, which is hard to set to an exact 30 min step on a phone.

## Design

- Custom starts at **4 h** (my call: the next length after the 3 h chip). Going back to a preset and then to Custom again keeps the last custom value while the sheet is open.
- The − button turns off at 30 min, and + turns off at 12 h. Their accessibility labels are "Shorter" and "Longer" ("Plus court", "Plus long"), so they are not confused with the temperature control's Decrease and Increase.
- **Reopening a running boost** (my call): the sheet selects the preset closest to the time left when it is within 15 min of it. Otherwise it selects Custom with the time left rounded to the nearest 30 min and clamped to 30 min – 12 h. So 85 min left selects 1 h 30, and 4 h 10 left selects Custom at 4 h.
- Labels: `30 min`, `N h`, `N h 30`, the same in English and French. The chip reads `Custom` / `Personnalisé`.
- The app still sends `{"setpoint": <v>, "minutes": <n>}`, where `n` is the chosen length.
- The pure rules (presets, step, bounds, reopen and label shape) live in one `BoostDurations` object with common tests. The sheet only draws them.
