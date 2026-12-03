# Widget connections: keep values, faster taps

Date: 2026-12-02. Author: Gekkotron. Status: awaiting approval.

## Why

Two things go wrong on the home-screen widget when the app is closed:

1. A value tile sometimes shows "—" instead of its value.
2. A button tile lags: the house reacts late after a tap.

## Goals

- A tile never loses a value it already had just because a refresh did not hear from the device.
- A tap reaches the house as fast as the phone can open a connection, with no job-queue wait in the normal case.
- A tap never waits behind a refresh.

## Non-goals

- No kept-alive connection and no push-driven updates: tiles still refresh every 15 minutes with the app closed.
- No change to the coded (alarm) path through `WidgetCodeActivity`; it keeps using the background job. (My call: it is a different entry point and was not reported as slow.)
- No change to what the tiles look like.

## Anti-goals

- A command sent twice (a light toggled on then off, a button pressed twice).
- An old value shown as if it were current.
- A tap lost because the fast path gave up silently.

## Approaches considered for the lag

- **A. Send straight from the tap**, background job as fallback. Removes the job-queue wait on every tap. Most code; needs a clear rule against double sends. **Chosen.**
- **B. Keep the connection warm ~30 s** after a tap or refresh. Simple, but the first tap stays as slow as today, and it costs battery. Not chosen.
- **C. A tap jumps ahead of a running refresh.** Cheap; only helps when they collide. **Chosen, with A.**

Chosen by Gekkotron on 2026-12-02: A + C. Step timings were not measured first; the timing log below is how the gain gets checked.

## Design

### 1. Keep the last value (the "—" bug)

Cause: a short session that settles without hearing a non-retained state (Zigbee2MQTT's default) resets it to `StateValue.Unknown` (`StateStore.settle()`), and `TileMapper.map` turns that into `TileValue.None`, replacing the tile's good value. The foreground mirror (`WidgetMirror`) hits the same path just after the app connects.

Change, in `TileMapper.map` only: when the incoming state is missing or `Unknown` and `previous` holds a real value, keep `previous.value`. `updatedAt` is already carried over, so the existing stale label (last-live time after 30 minutes) marks it as old.

- `Unsupported`, and values that legitimately map to `None` (an idle media player), still show "—".
- `available` keeps coming from the new state.
- `StateStore` and the app's own screens are untouched.

### 2. Send straight from the tap (A)

Today: `SendCallback` enqueues expedited work, then marks the tile pending; the worker opens the session.

New flow in `SendCallback`:

1. Mark the tile pending first, so the tap shows at once.
2. Try the command directly, in the tap's own broadcast window, through the same `WidgetRefresher.send` / `HeadlessEntities.send` path the worker uses.
3. The direct try has a deadline for "connected and command published". My call: about 5 s, and the whole direct try stays under about 8 s (the builder checks the real limit of Glance's action broadcast and adjusts).

The rule against double sends is one point of no return, the publish:

- **Not published by the deadline, or the session failed before publishing** (offline, no background network, entity not found yet): close the session and enqueue the existing `WidgetCommandWorker`. Behaviour from there is exactly today's.
- **Published:** never fall back to the worker. Wait for the confirmation in the time that is left. If time runs out first, leave the tile pending and queue a refresh (`refreshNow`) to settle it.

`HeadlessEntities.send` therefore has to tell "gave up before publishing" apart from "published, not confirmed"; today both can come back as `NotConfirmed` or `Failed`. Left to the builder: the exact result type and where the deadline lives.

An auth failure or "not configured" is shown as today, with no fallback (the worker would fail the same way).

### 3. A tap jumps the queue (C)

`HeadlessEntities` runs one session at a time behind a mutex. New rule: a `send` that arrives while a `refresh` session is running cancels that refresh and takes the lock.

- The cancelled refresh closes its connection before the tap's session opens (same client id).
- A cancelled refresh changes nothing in the snapshot: it must not mark the house offline.
- After the send, a refresh is queued again so the tiles still get their update.
- Two sends still run one after the other, in tap order.

### 4. Timing log

Debug-level log lines for one tap: tap received, session connected, command published, confirmed (or fallback taken), each with elapsed ms. This is how the result is checked on the phone, and it stays in for later.

## Testing

- `TileMapperTest`: `Unknown` or missing state keeps the previous value and `updatedAt`; first-ever `Unknown` gives `None`; `Unsupported` still gives `None`.
- `HeadlessEntities` tests: deadline before publish reports "not sent"; after publish it never does; a send cancels a running refresh, which leaves no trace.
- `WidgetRefresher` / callback tests: fallback enqueues the worker exactly once when not sent, never when published.
- On the phone (already attached, no emulator): app closed, tap a button tile a few times and read the timing log; leave a Zigbee sensor tile through two refreshes and check it keeps its value.

## Left to the builder

- Result type for "not sent" and the exact deadlines.
- Whether the direct try lives in `WidgetRefresher` or a small new class next to it.
- Log tag and format, following the project's existing logging.
