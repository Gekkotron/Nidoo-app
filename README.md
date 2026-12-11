# Nidoo

[![CI](https://github.com/Gekkotron/Nidoo-app/actions/workflows/ci.yml/badge.svg)](https://github.com/Gekkotron/Nidoo-app/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/Gekkotron/Nidoo-app/graph/badge.svg)](https://codecov.io/gh/Gekkotron/Nidoo-app)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

A beautiful, self-discovering home-automation app for Android and iOS, built with Kotlin Multiplatform (Jetpack Compose on Android).

Nidoo talks **MQTT** directly. It connects to your local broker at home and goes through an end-to-end encrypted [Nidoo-gateway](https://github.com/Gekkotron/Nidoo-gateway) when you're away. It builds its dashboard from **Home Assistant MQTT Discovery** messages, so devices appear on their own, with no hard-coded device list.

> **Status:** works against a real [Nidoo](https://github.com/Gekkotron/Nidoo) hub, at home over MQTT and away through Nidoo-gateway, set up by scanning the hub's QR code. It covers Home and dashboards, Energy, Security, History, Flows, climate, alerts and push notifications, voice through the hub's assistant, home-screen widgets and status-bar device controls. The Android app is the one that ships today. The domain core (`:core:model`, `:core:state`, `:core:source`, the hub clients) is already Kotlin Multiplatform, and the iOS targets and app are being built on top of it. The debug build can still run against a built-in demo house (see [Try the demo](#try-the-demo)). Design specs live in [docs/superpowers/specs/](docs/superpowers/specs/), mockups in [docs/design/mockups/](docs/design/mockups/).

## Screenshots

<p align="center">
  <img src="docs/images/screen-rooms.png" width="24%" alt="Home in Night Glass: one card per room with its temperature, lights and shutters, and one-tap buttons for the whole room">
  <img src="docs/images/screen-room.png" width="24%" alt="The living room in Ivoire: a sensor strip, then lights, shutters, climate, plugs and media">
  <img src="docs/images/screen-history.png" width="24%" alt="History of the house's power over 24 hours, with min, average and max">
  <img src="docs/images/screen-alerts.png" width="24%" alt="Alerts grouped by day: door, camera, alarm, energy and gateway events">
</p>

Rooms, a room, History and Alerts, in the Night Glass and Ivoire themes. These are rendered from the demo fixtures by the `*ScreenshotTest` unit tests, which write to each module's `build/screenshots/`.

## Living icons

<p align="center">
  <img src="docs/images/ac.svg" width="49%" alt="The AC icon blowing cool, warm and dry air, then switching off">
  <img src="docs/images/robot.svg" width="49%" alt="The robot vacuum cleaning a room row by row, returning to its dock and charging">
</p>

Home cards are drawn, not emoji: the AC's airflow takes its mode's colour, the robot cleans its room row by row and charges in its dock.

## Modules

| Module | Role |
|---|---|
| `:core:model` | Domain types: `Entity`, `StateValue`, `Command`, `UiOverride`, `Area`, hub groups, units |
| `:core:crypto` | AES-256-GCM envelope for Nidoo-gateway |
| `:core:transport` | `MqttTransport` contract, direct MQTT, the gateway transport and the LAN-or-gateway selector with make-before-break handover |
| `:core:state` | Jinja-subset templates, one mapper per kind, `StateStore`, optimistic `CommandTracker` |
| `:core:source` | HA MQTT Discovery parser and `MqttDiscoverySource` |
| `:core:data` | Connection profiles, the setup QR payload, preferences, Keystore-backed secrets, the entity cache |
| `:core:connection` | The connection wiring both apps share: the discovery session, the transport factory with the platform links injected, and the onboarding connection test |
| `:core:history` | Client for the hub's history API: sensor series, energy totals, last change |
| `:core:dashboards` | The hub's dashboards and their layout |
| `:core:flows` | The hub's flows: list and enable/disable |
| `:core:climate` | Climate zones and room boost |
| `:core:assist` | Client for the hub's voice assistant |
| `:core:alerts` | Alert store (Room), parsing, and Frigate snapshots and clips |
| `:core:push` | Firebase messaging: token registration, alert notifications, replies, presence refresh |
| `:core:demo` | In-process demo broker with a fake house (discovery, state, echoed commands, live power) |
| `:core:designsystem` | Night Glass / Ivoire tokens, bundled Inter + Manrope, cards, pills, chips, icons, charts |
| `:shared` | Kotlin Multiplatform module shared by the Android and iOS apps (migration in progress) |
| `:feature:onboarding` | Welcome, QR scan or manual setup, connection test, notification permission |
| `:feature:home` | Home and dashboards: rooms, favorites, cards, groups, control and customize sheets, Climat banner |
| `:feature:energy` | Live power flow (Flux and Orbite views), today's totals, consumers |
| `:feature:security` | Alarm panel, sensors and time since their last change |
| `:feature:history` | Sensor and energy charts |
| `:feature:automations` | Flows tab |
| `:feature:alerts` | Alert list and detail, with snapshots and video |
| `:feature:voice` | Voice sheet: speech capture and the hub's spoken answer |
| `:feature:widget` | Home-screen widgets (Glance): device tiles and voice |
| `:feature:controls` | Device controls in the Android status-bar panel |
| `:feature:settings` | Settings sub-pages: connection, notifications, presence, voice, room order, licences |
| `:app` | Hilt graph, Navigation 3, demo-mode wiring |
| `iosApp/` | iOS shell (XcodeGen spec, SwiftUI host) that runs the shared Compose root from the `Nidoo` framework built by `:shared` |

## Try the demo

With a phone connected over USB (developer mode on):

```bash
./gradlew :app:installDebug
adb shell am start -n com.gekkotron.nidoo.debug/com.gekkotron.nidoo.MainActivity
```

The debug build talks to a built-in demo house, so no broker is needed.

Build and test: `./gradlew check koverXmlReport`.

Lint: `./gradlew :app:lintDebug` lints the app and every module it depends on, as CI does. Issues listed in `app/lint-baseline.xml` are ignored, so only new ones fail; Compose and translation warnings count as errors. After fixing baselined issues, refresh the baseline with `./gradlew :app:updateLintBaseline`.

The shared modules' tests also run on iOS, but only on CI: they need the iOS Simulator, which `check` does not boot on your Mac. To run them locally, add `-Pnidoo.iosTests` (this boots a Simulator).

## Run on your iPhone

The iOS app sets itself up like the Android one, by scanning the hub's QR code or by entering the broker by hand. It then shows the live connection (direct at home, through the gateway away) and how many devices the hub announced. Home, dashboards and Settings come next. It installs from Xcode with a free Apple ID; no paid developer account is needed.

1. Install the tools: Xcode, then `brew install xcodegen`. In Xcode → Settings → Accounts, add your Apple ID (a Personal Team is enough).
2. Set up signing, once:

   ```bash
   cp iosApp/Configuration/Local.xcconfig.example iosApp/Configuration/Local.xcconfig
   ```

   Fill in `DEVELOPMENT_TEAM` (your team ID, shown in Xcode → Settings → Accounts). If Xcode later says the bundle id is not available, uncomment `PRODUCT_BUNDLE_IDENTIFIER` there and pick your own.
3. Generate and open the project:

   ```bash
   xcodegen generate --spec iosApp/project.yml && open iosApp/Nidoo.xcodeproj
   ```

   The first build compiles the shared Kotlin code for iOS and takes several minutes.
4. On the iPhone: turn on Developer Mode (Settings → Privacy & Security → Developer Mode), connect it to the Mac, pick it as the run destination in Xcode and press Run. The first time, trust your developer profile in Settings → General → VPN & Device Management.

### Keeping it past 7 days

With a free Apple ID, Apple signs the app for 7 days. [SideStore](https://docs.sidestore.io) renews that signature from the phone itself, so the app keeps working without the Mac:

1. Install SideStore once, following its [installation guide](https://docs.sidestore.io/docs/installation/prerequisites): the LocalDevVPN app on the iPhone, then iloader on the Mac to install SideStore.
2. Build an `.ipa` of Nidoo: in Xcode, Product → Archive, then Distribute App → Custom → Debugging, and copy the `.ipa` to the iPhone (AirDrop or Files).
3. Open it with SideStore. SideStore refreshes it before the 7 days run out; keep LocalDevVPN connected when it does.

Free Apple ID limits still apply: at most 3 sideloaded apps at once (SideStore counts as one) and no push notifications.

## Screenshot tests

`:core:designsystem-screenshots` holds the design system's Compose screenshot tests (AGP test suites, experimental) that render a sheet of the design system and the opening icons in both Night Glass and Ivoire. They catch unintended theme changes.

```bash
# Validate against the committed references
./gradlew :core:designsystem-screenshots:testDebugScreenshotTestDefaultTestSuite

# Regenerate the references after an intended visual change
./gradlew :core:designsystem-screenshots:updateDebugScreenshotTestDefaultTestSuite
```

The sources live in `core/designsystem-screenshots/src/screenshotTest/` and the reference PNGs in `core/designsystem-screenshots/src/screenshotTestDefaultDebug/reference/`. This is local only: `check` and CI do not run it.

## Highlights

- Live state over MQTT subscriptions, with no polling.
- Automatic switching between direct Wi-Fi and the encrypted gateway, without losing messages.
- Setup in one scan: the hub's QR code carries the broker, the gateway and the history address.
- Device discovery via `homeassistant/…/config`, plus `nidoo/ui/…` overrides (rename, rooms, order, card style). Lights, switches, covers, climate, water heaters, sensors, alarm panels, vacuums, media players, buttons, numbers and selects.
- Home with favorites and groups, plus the hub's own dashboards (House ▾ switcher).
- Energy: live power flow between solar, grid, battery and the house, in Flux and Orbite views.
- Security: alarm panel with code keypad, and time since each sensor last changed.
- Climate: zone state and room boost, sent to the hub.
- Flows: the hub's automations, filtered by room, with an enable toggle.
- Voice: ask the hub's assistant and hear its answer, from the app or a widget.
- Push notifications, with the device token registered over MQTT, Frigate snapshots and clips, and optional phone presence.
- Home-screen widgets and device controls in the status-bar panel.
- Night Glass (dark) and Ivoire (light) themes.
- History: sensor and energy charts (1 h to 30 d, kWh per day) read from the hub's history API. It is found automatically at `http://<broker host>:8090` (the history API runs next to Mosquitto); Settings → History service (or `history.url` in the setup QR, `tools/setup-qr.py --history-url`) only overrides that. Away from home, add `<broker host>:8090` to the gateway key's rules once.

## Dependency updates

[Renovate](https://docs.renovatebot.com/) opens update PRs on Monday mornings (Paris time), from [`.github/renovate.json`](.github/renovate.json). It reads `gradle/libs.versions.toml`, the Gradle wrapper, the workflows and the SwiftPM packages in `iosApp/project.yml` (CocoaMQTT). The Dependency Dashboard issue lists everything pending.

Some versions only work as a set, so each set comes in one PR:

- **Kotlin, KSP and Compose Multiplatform**, with JetBrains' multiplatform lifecycle and Navigation 3, and the Compose BOM. KSP must support the Kotlin version, and CMP must support both. `cmp-material3` is the material3 version the CMP Gradle plugin maps to, and `composeBom` the androidx.compose line that CMP's Android artifacts map to.
- **Room and `sqlite-bundled`.** `sqlite-bundled` (iOS only) is pinned to the androidx.sqlite version that `room-runtime` resolves to; check it with `./gradlew :core:alerts:dependencies`. androidx.sqlite releases more often than Room, so this PR waits for a tick on the Dependency Dashboard: tick it when Room itself has moved.
- **AndroidX** and **GitHub Actions** each come as one PR. The JDK that `setup-java` installs comes on its own.

## License

Copyright 2026 Gekkotron. Licensed under the [Apache License 2.0](LICENSE).
