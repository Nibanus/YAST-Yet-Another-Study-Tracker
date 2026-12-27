<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.svg" />
    <img alt="YAST — Yet Another Study Tracker" src="docs/assets/banner-light.svg" width="100%" />
  </picture>

  <br /><br />

  **A calm, offline-first native Android study timer, habit tracker, and deterministic analytics instrument.**

  <p>
    <a href="https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/actions/workflows/ci.yml">
      <img src="https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/actions/workflows/ci.yml/badge.svg" alt="CI" />
    </a>
    <img src="https://img.shields.io/badge/Android-12%2B%20(API%2031--36)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+ (API 31–36)" />
    <img src="https://img.shields.io/badge/Kotlin-2.4.21%20%2B%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21 + Jetpack Compose" />
    <a href="docs/PRIVACY_AND_DATA.md">
      <img src="https://img.shields.io/badge/Permission-Zero%20INTERNET-2E8540?style=flat-square" alt="Zero INTERNET Permission" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/badge/License-MIT-4A6FA5?style=flat-square" alt="MIT License" />
    </a>
  </p>

  <p>
    <a href="#core-features">Features</a> &nbsp;·&nbsp;
    <a href="#zero-invasive-permissions">Privacy</a> &nbsp;·&nbsp;
    <a href="#tech-stack--modules">Architecture</a> &nbsp;·&nbsp;
    <a href="#quick-build--test">Build</a> &nbsp;·&nbsp;
    <a href="#documentation-map">Docs</a> &nbsp;·&nbsp;
    <a href="CONTRIBUTING.md">Contributing</a>
  </p>
</div>

---

## Why YAST?

1. **100% Offline & Private** — Permanently zero `INTERNET` permission, enforced automatically on every debug and release merged `AndroidManifest.xml` by a CI Gradle guard (`verifyManifestPermissions`). No accounts, no cloud servers, no telemetry, no ads, and no subscriptions.
2. **100% Deterministic** — Zero AI/LLM filler, zero chatbots, and zero fabricated motivational blurbs. Every trend line, Hamilton 100% subject breakdown, forgiving streak, sleep/energy correlation, and `1–31` monthly journal chart is transparent math over local SQLite.
3. **Built for Real Mid-Range Hardware** — Profiled and tuned on Snapdragon 680 / Adreno 610: analytic rounded surfaces, zero root backdrop blur on scrolling lists, single-Canvas charts, bundled Baseline Profiles, and a lean single-DEX `~6.4–6.7 MB` R8 APK.
4. **Open Local Data** — Your study history belongs solely to you. Export anytime via Android Storage Access Framework (SAF) to RFC 4180 CSV, full JSON (`StudyTrackerExportV1`), raw SQLite (`VACUUM INTO`), or SHA-256 verified `.motbackup` ZIP archives with optional scheduled auto-backup.

---

## Core Features

### Focus & Precision Timer
- **Three Distraction-Free Modes:** `Stopwatch`, `Flowtime` (proportional earned break ratio), and `Countdown` — strictly zero Pomodoro timers.
- **Monotonic Reliability:** Elapsed time is computed from `SystemClock.elapsedRealtime()` (immune to NTP/DST jumps), backed by 60-second SQLite WAL heartbeats, `BOOT_COUNT` reboot/process-death recovery, and a `specialUse` foreground service with Android 16 Promoted Live Updates.
- **Living Chronometer & 4 Clock Faces:** Draggable `LivingChronometerCapsule` morphing seamlessly into full-screen Focus Mode with `Swiss Minimalist`, `Chronometer Ring`, `Mechanical Split-Flap`, and burn-in-safe `Calm OLED Dim` faces.
- **Focus Craft & Genuine Audio:** Incremental `Sand Mandala` ambient canvas, time-locked `Break 2048` mini-game, and 7 bundled real Public Domain acoustic `.ogg` recordings (`0.89 MB` total: rain, fireplace, library, stream, and 3 interval chimes) plus SAF custom local audio import (`.mp3`, `.ogg`, `.wav`, `.m4a`, `.flac`).

### Habits & Daily Planning
- **Dedicated `Habits` Tab:** Flexible `1–7 days/week` frequency targets, weekday schedule masks, multi-count daily steppers (`1..12`), a 7-day interactive completion strip, and 12-week OKLCH habit heatmaps.
- **Structured Study Taxonomy:** Subjects with 12-slot WCAG AA OKLCH colors, optional 1-level Sub-Topics, and cross-cutting Tags.
- **Humane Planning:** Subject-linked Todos with weekday recurrence and explicit *"Yesterday's Unfinished"* rollover (never silent cloning), deterministic Chapter Schedule planner, multi-subject D-Day countdown goals, and guilt-free Rest Days.

### 24h Timeline, Insights & Monthly Chronicle
- **Dual 24-Hour Timeline:** Switch smoothly between a pinch-zoom continuous timeline and a YPT-style `24×6` 10-minute proportional grid with manual session Add, Edit, Trim, Split, and Delete (atomically recomputing affected rollups).
- **Apple-Health-Style `Overview`:** `ConicalActivityRing`, Forgiving Streaks & Weekly Consistency %, rolling `SMA-7` / `SMA-30` momentum, Hamilton 100% subject shares, 16-week contribution heatmap, Living Session Mosaic, Sleep/Energy correlations, and D-Day pace readouts.
- **Hobonichi-Style `1–31` Monthly Chronicle:** Full-month editorial spread combining `Study | Sleep` dual-axis duration bars, Bedtime & Wake clock-time dot-line curves, 1-line daily notes, a habit/study mini-block strip, and tap-any-day check-ins with tactile Bedtime & Wake pickers.

### Studio, Widgets & System Integration
- **Live OKLCH Theme Studio:** 6 curated starter themes (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*), live WCAG AA contrast solver, Android 12+ Material You Dynamic Color opt-in, custom photo wallpapers, and sandboxed `.mottheme.json` + compact `MOT1:` share codes.
- **6 Jetpack Glance Home Widgets:**
  - `YAST · Study Calendar` (monthly grid with `HH:MM` durations & heat shading)
  - `YAST · Study Totals` (Today / This Week / This Month pill)
  - `YAST · Daily Habits` (1-tap daily check-off list)
  - `YAST · Quick Timer` (compact play / pause / stop pill)
  - `YAST · Today` (daily total, multi-subject progress bar, pinned D-Day, quick-start subjects)
  - `YAST · Consistency Strip` (4-week heatmap, weekly consistency %, forgiving streak)
- **Quick Settings Tile:** Start, pause, or inspect your study timer directly from Android Quick Settings (`YastQuickTimerTileService`).

---

## Zero-Invasive Permissions

YAST sets `android:allowBackup="false"` and keeps its manifest minimal and auditable. Every debug and release build runs `verifyManifestPermissions` to verify the merged manifest against our permanent blocklist.

### Declared Permissions (`7` total in `app/src/main/AndroidManifest.xml`)

| Permission | Purpose |
|---|---|
| `FOREGROUND_SERVICE` | Runs the persistent study chronometer service while the app is backgrounded or screen-off. |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Android 14+ foreground service declaration for long-running user-initiated study timing. |
| `POST_NOTIFICATIONS` | Optional runtime permission (Android 13+) to display the live timer notification and cues. |
| `POST_PROMOTED_NOTIFICATIONS` | Opt-in Android 16 Promoted Live Update chip on the status bar and lock screen. |
| `RECEIVE_BOOT_COMPLETED` | Reconciles interrupted timer checkpoints in Room after a reboot and posts a recovery notice. |
| `VIBRATE` | Tactile confirmation haptics and silent interval alerts. |
| `SCHEDULE_EXACT_ALARM` | Precise countdown/break completion cues (falls back gracefully when not granted). |

### CI-Enforced Forbidden Permissions (`10` permanently blocked)

`verifyDebugManifestPermissions` and `verifyReleaseManifestPermissions` fail the build if any of these appear in the merged manifest:

`INTERNET` · `BIND_ACCESSIBILITY_SERVICE` · `PACKAGE_USAGE_STATS` · `SYSTEM_ALERT_WINDOW` · `QUERY_ALL_PACKAGES` · `USE_EXACT_ALARM` · `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` · `READ_EXTERNAL_STORAGE` · `WRITE_EXTERNAL_STORAGE` · `MANAGE_EXTERNAL_STORAGE`

See [docs/PRIVACY_AND_DATA.md](docs/PRIVACY_AND_DATA.md) for the complete permission audit, data formats, and atomic restore guarantees.

---

## Tech Stack & Modules

Built 100% natively with **Kotlin `2.4.21`**, **AGP `9.3.3`**, **Gradle `9.7.0`**, **Jetpack Compose (BOM `2026.06.01`)**, **Room `2.8.5` (SQLite WAL)**, **Hilt `2.61`**, **Jetpack Glance `1.2.0`**, and **WorkManager `2.12.0`**, targeting **Android 12–16 (`minSdk 31`, `compileSdk 36`, `targetSdk 36`)** with **325 unit tests** across 5 modules.

| Module | Type | Responsibilities |
|---|---|---|
| `:app` | Android Application | 5-tab adaptive Compose UI (`Today`, `Habits`, `Timeline`, `Insights`, `Studio`), Focus Mode, 6 Glance widgets, audio controller, SAF auto-backup worker, Quick Settings Tile, and `verifyManifestPermissions` CI guard. |
| `:core:model` | Pure Kotlin JVM | Immutable domain models, RFC 9562 UUIDv7, DST-safe `DayBoundarySplitter`, deterministic analytics/habit/chronicle math, OKLCH WCAG AA contrast solver, and `MOT1:` theme codec. |
| `:core:database` | Android Library | Room `2.8.5` SQLite WAL database (**22 tables**, schema **v4**), explicit non-destructive migrations (`1→2→3→4`), atomic `RollupRebuilder`, DataStore preferences, and CSV/JSON/SQLite/`.motbackup` portability engine. |
| `:core:timer` | Android Library | Monotonic `SystemClock.elapsedRealtime()` `TimerEngine`, 60s WAL heartbeats, `BOOT_COUNT` reboot recovery, and `TimerForegroundService`. |
| `:core:designsystem` | Android Library | `StudyTrackerTheme`, OKLCH palettes, tabular numeral (`tnum`) typography, analytic rounded shapes, spring physics, `ConicalActivityRing`, and `VibratorManager` haptics. |
| `:benchmark` | Android Test | Macrobenchmark startup, scrolling, and chart-scrubbing suites plus Baseline Profile generator (`baseline-prof.txt`). |

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for module diagrams, timer invariants, database schema details, and Compose performance architecture.

---

## Quick Build & Test

**Requirements:** JDK 21 (Eclipse Temurin recommended) and Android SDK 36 (`platforms;android-36`, `build-tools;36.1.0`, `platform-tools`).

### Linux / macOS

```bash
# Run all 325 unit tests across all 5 modules
./gradlew :core:model:test :core:database:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:timer:testDebugUnitTest :app:testDebugUnitTest

# Verify zero INTERNET & zero invasive permissions on debug + release merged manifests
./gradlew :app:verifyManifestPermissions

# Build the R8-minified, Baseline-Profile-bundled benchmark APK (~6.7 MB)
./gradlew :app:assembleBenchmark
```

### Windows PowerShell

```powershell
# Run all 325 unit tests across all 5 modules
.\gradlew.bat :core:model:test :core:database:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:timer:testDebugUnitTest :app:testDebugUnitTest

# Verify zero INTERNET & zero invasive permissions on debug + release merged manifests
.\gradlew.bat :app:verifyManifestPermissions

# Build the R8-minified, Baseline-Profile-bundled benchmark APK (~6.7 MB)
.\gradlew.bat :app:assembleBenchmark
```

See [docs/BUILDING.md](docs/BUILDING.md) for full SDK setup, ADB side-loading (`adb install -r -d` to preserve your local Room database), and Macrobenchmark instructions.

---

## Documentation Map

| Document | Contents |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Module graph, monotonic timer engine, Room v4 WAL schema & rollups, and Compose performance architecture. |
| [docs/PRIVACY_AND_DATA.md](docs/PRIVACY_AND_DATA.md) | Complete permission audit, offline threat model, CSV/JSON/SQLite/`.motbackup` formats, and atomic restore safety. |
| [docs/BUILDING.md](docs/BUILDING.md) | JDK 21 & Android SDK 36 setup, build/test commands, ADB installation, and Baseline Profile generation. |
| [docs/AUDIO_LICENSES.md](docs/AUDIO_LICENSES.md) | Provenance, technical specs, and Public Domain licensing for all 7 bundled acoustic `.ogg` recordings. |
| [docs/plan/00-master-plan.md](docs/plan/00-master-plan.md) | Master product vision plus deep-dive engineering, UX, analytics, and QA specs in [`docs/plan/`](docs/plan/). |
| [CHANGELOG.md](CHANGELOG.md) | Full milestone history from initial scaffold through Room v4 Monthly Chronicle. |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Scope boundaries, Compose/Room engineering guardrails, PR verification checklist, and commit style. |
| [SECURITY.md](SECURITY.md) | Offline security posture, backup validation defenses, and responsible vulnerability reporting. |

---

## License & Credits

- **License:** Released under the [MIT License](LICENSE) — Copyright © 2026 Tạ Tấn Long.
- **Audio Credits:** All 7 bundled ambient and chime recordings in `app/src/main/res/raw/` are real-world acoustic recordings dedicated to the **Public Domain** via Wikimedia Commons and PDSounds.org. See [docs/AUDIO_LICENSES.md](docs/AUDIO_LICENSES.md) for per-track attribution and direct source links.
