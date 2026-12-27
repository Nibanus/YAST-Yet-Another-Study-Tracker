# Architecture Overview — Yet Another Study Tracker (YAST)

**Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`) is a local-first, native Android study timer, habit tracker, and deterministic analytics instrument targeting **Android 12–16** (`minSdk = 31`, `compileSdk = 36`, `targetSdk = 36`).

This document describes the live module graph, timer state machine, SQLite WAL persistence layer, and real-hardware Jetpack Compose performance architecture.

---

## 1. Module Dependency Graph

YAST is organized into **6 focused Gradle modules** declared in [`settings.gradle.kts`](../settings.gradle.kts), with strict unidirectional dependencies and a pure-JVM domain core:

```mermaid
flowchart TD
    app[":app<br/>Android Application<br/>UI Features, Calendar Import, Glance Widgets, QS Tile, AutoBackup"]
    benchmark[":benchmark<br/>Android Test<br/>Macrobenchmark & BaselineProfileGenerator"]
    timer[":core:timer<br/>Android Library<br/>TimerEngine, Clocks, FGS, Boot Recovery"]
    database[":core:database<br/>Android Library<br/>Room v4 WAL (22 Tables), Migrations, Rollups, Backup/Export"]
    designsystem[":core:designsystem<br/>Android Library<br/>Theme Tokens, Analytic Shapes, Motion, Haptics"]
    model[":core:model<br/>Pure Kotlin JVM<br/>Domain Models, UUIDv7, DST Splitter, Deterministic Math"]

    app --> model
    app --> database
    app --> timer
    app --> designsystem
    timer --> model
    timer --> database
    database --> model
    benchmark -.->|targets| app
```

> **Note:** `:core:designsystem` is intentionally self-contained (zero internal module dependencies) so typography, analytic shapes, spring motion, and haptic engines remain reusable and cycle-free.

---

## 2. Module Responsibilities & Unit Test Coverage

YAST maintains **352 JVM unit tests** across its 5 application and library modules, plus on-device Macrobenchmark and Baseline Profile instrumentation in `:benchmark`:

| Module | Plugin Type | Internal Deps | Key Responsibilities | Unit Tests |
|---|---|---|---|---:|
| `:core:model` | Kotlin JVM (`kotlin-jvm`) | None | Pure-JVM immutable domain models, RFC 9562 `UuidV7`, DST-safe `DayBoundarySplitter`, `StudyDayKey`, `TimelineGridCalculator`, deterministic analytics (`AnalyticsCalculator`, `MonthlyChronicleCalculator`, `ContextCorrelationCalculator`, `SessionMosaicCalculator`, `ChapterSchedulePlanner`), `HabitCalculator`, zero-dependency RFC 5545 `IcsCalendarParser` & `CalendarImportPlanner`, OKLCH contrast solver & `ThemeSpecV1` (`MOT1:` codec), `StudyTrackerExportV1` / `BackupManifestV1` | **116** (19 suites) |
| `:core:database` | Android Library (`room`, `hilt`, `ksp`) | `:core:model` | Room `2.8.5` SQLite WAL database (`StudyTrackerDatabase` v4, 22 tables), non-destructive migrations (`1→2→3→4`), incremental `RollupCalculator` & `RollupRebuilder`, `SessionEditorService`, `DataPortabilityCodec` / `DataPortabilityService` (CSV/JSON/SQLite/`.motbackup` + atomic restore), `UserPreferencesRepository` (DataStore) | **44** (11 suites) |
| `:core:timer` | Android Library (`hilt`, `ksp`) | `:core:model`, `:core:database` | Singleton `TimerEngine`, `MonotonicClock` (`SystemClock.elapsedRealtime()`), `BootCountProvider`, `RoomTimerPersistencePort`, `TimerForegroundService` (`specialUse`), `TimerNotificationBuilder` (API 36 Promoted Live Updates), `BootRecoveryReceiver`, 72-hour soak suite | **29** (2 suites) |
| `:core:designsystem` | Android Library (`kotlin-compose`) | None | `StudyTrackerThemeTokens`, optical `.sp` `StudyTrackerTypography` (`tnum, lnum`), hardware-fast analytic `StudyTrackerShapes` & `drawStudySquircle`, `StudyTrackerMotion` springs, `HapticEngine`, `FrostedSurface` tier resolver, `RollingTabularText`, `ConicalActivityRing`, tactile pickers | **37** (10 suites) |
| `:app` | Android Application (`kotlin-compose`, `hilt`, `ksp`) | `:core:model`, `:core:database`, `:core:timer`, `:core:designsystem` | 5-tab adaptive `MainAppShell` (`Today`, `Habits`, `Timeline`, `Insights`, `Studio`), Focus Mode + `SandMandalaCanvas`, Google Calendar Import (`DeviceCalendarReader`, `HttpsIcalUrlFetcher`, `CalendarImportViewModel`, `CalendarImportScreen`), custom Canvas visualizations, 6 Jetpack Glance widgets (`CompactTimerPill`, `TodayCommandCenter`, `HeatmapStrip`, `MonthlyCalendar`, `StudyTotalsPill`, `HabitTracker`), `YastQuickTimerTileService`, `AutoBackupWorker` & `BackupRotationPlanner`, `CustomAudioImporter`, CI manifest permission audit (9 declared / 9 CI-blocked) | **126** (13 suites) |
| `:benchmark` | Android Test (`android-test`) | Targets `:app` | `StartupBenchmark` (TTID cold/warm startup), `ScrollAndScrubBenchmark` (120Hz frame timing), `BaselineProfileGenerator` | Instrumented |
| **Total** | | | | **352** |

---

## 3. Monotonic Timer Engine (`:core:timer`)

[`TimerEngine`](../core/timer/src/main/kotlin/com/nibanus/studytracker/core/timer/TimerEngine.kt) is a `@Singleton` state machine serialized by a single `Mutex` and engineered so study durations remain mathematically incorruptible across Doze, OEM process kills, NTP/manual wall-clock changes, DST transitions, and device reboots:

- **Monotonic Elapsed Math (`SystemClock.elapsedRealtime()`):** All active and pause durations are derived strictly from `MonotonicClock.elapsedRealtimeMs()`, never wall-clock deltas. Session start/end timestamps are anchored from monotonic deltas so manual clock shifts or DST spring-forward/fall-back jumps cannot stretch or corrupt elapsed time.
- **Zero 1Hz `StateFlow` Spam:** `TimerEngine.liveState` (`StateFlow<LiveTimerState>`) emits **only** on discrete state transitions (start, pause, resume, subject switch, break transition, day-boundary split, stop). Live clocks tick exclusively in leaf Compose nodes reading `MonotonicClock.elapsedRealtimeMs()`, keeping the parent screen tree completely un-recomposed during steady-state timing.
- **60-Second WAL Heartbeats:** While a session is running, an internal coroutine persists a lightweight checkpoint to `active_timer_state` every 60 seconds in SQLite WAL mode.
- **Automatic Day-Reset Boundary Splitting:** Schedules a single exact wake at `StudyDayKey.nextDayResetUtcMs`, atomically finalizes the completed logical-day piece with a shared `splitGroupId`, and continues seamlessly in the next study day.
- **Process-Death vs. Device-Reboot Recovery (`BOOT_COUNT`):** Every checkpoint records `Settings.Global.BOOT_COUNT` (`BootCountProvider`) plus `lastCheckpointUtcMs` / `lastCheckpointElapsedMs`:
  - **Same-boot process death:** Resumes 100% losslessly from monotonic elapsed time.
  - **Device reboot (`BOOT_COUNT` mismatch or `ACTION_SHUTDOWN` marker):** Caps elapsed duration safely at the last heartbeat or shutdown timestamp and posts a standard recovery notification via `BootRecoveryReceiver` — **never** logging phantom overnight hours and **never** calling `startForegroundService()` from `BOOT_COMPLETED`.
- **`TimerForegroundService` (`specialUse`) & Android 16 Promoted Live Updates:**
  - Runs as `android:foregroundServiceType="specialUse"` with defensive `onTimeout()` flushing a final WAL checkpoint before stopping cleanly.
  - Uses native Android `setUsesChronometer(true)` so SystemUI renders the ticking notification timer with zero 1Hz CPU wakeups.
  - On Android 16 (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA`) when `NotificationManager.canPostPromotedNotifications()` is granted, [`TimerNotificationBuilder`](../core/timer/src/main/kotlin/com/nibanus/studytracker/core/timer/service/TimerNotificationBuilder.kt) enables `setRequestPromotedOngoing(true)`, `setColor(subjectArgb)`, and `setShortCriticalText(...)` — strictly avoiding `setColorized(true)` and custom `RemoteViews`.

---

## 4. Local-First SQLite WAL Persistence (`:core:database`)

[`StudyTrackerDatabase`](../core/database/src/main/kotlin/com/nibanus/studytracker/core/database/StudyTrackerDatabase.kt) uses **Room `2.8.5`** in `WRITE_AHEAD_LOGGING` mode (`study_tracker.db`) configured in [`DatabaseModule`](../core/database/src/main/kotlin/com/nibanus/studytracker/core/database/di/DatabaseModule.kt) with `PRAGMA foreign_keys = ON`, `synchronous = NORMAL`, `temp_store = MEMORY`, `cache_size = -16000` (16 MB), `busy_timeout = 5000`, and `mmap_size = 67108864` (64 MB).

### Schema v4 — 22 Physical Tables

| Group | Tables |
|---|---|
| **Core Timing & Taxonomy (9)** | `subjects`, `sub_topics`, `tags`, `session_tags`, `study_sessions`, `session_pauses`, `active_timer_state`, `active_session_pauses`, `themes` |
| **Planning & Context (6)** | `todos`, `dday_goals`, `dday_goal_subjects`, `rest_days`, `daily_checkins`, `custom_sounds` |
| **Habits (2)** | `habits`, `habit_logs` |
| **Precomputed Analytics Rollups (5)** | `active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, `daily_duration_buckets`, `rollup_metadata` |

### Key Persistence Invariants

- **RFC 9562 Monotonic UUIDv7 Primary Keys (`UuidV7`):** Time-ordered 128-bit IDs preserve B-tree insertion locality and deterministic ordering across sessions, subjects, and habits.
- **DST-Safe `DayBoundarySplitter`:** Splits sessions crossing configurable day-reset boundaries (`00:00` default, up to `06:00`) using `ZoneId` rules with zero millisecond loss across 23-hour spring-forward or 25-hour fall-back days, merging micro-pauses (`<= pauseMergeGraceSec`) while preserving cross-boundary continuity via `splitGroupId`.
- **Precomputed Incremental Rollups:** Every session finalize, edit, split, or delete atomically re-aggregates only the affected `study_day_key`(s) into `daily_subject_rollups`, `hourly_activity_rollups`, `active_segments`, and `daily_duration_buckets` — enabling sub-50 ms Insights queries even at 3+ years of history (`ThreeYearScaleStressTest`).
- **Explicit Non-Destructive Migrations:** [`DatabaseMigrations`](../core/database/src/main/kotlin/com/nibanus/studytracker/core/database/DatabaseMigrations.kt) registers `MIGRATION_1_2` (`focus_feel`, `daily_checkins`, `custom_sounds`), `MIGRATION_2_3` (`habits`, `habit_logs` + `index_habit_logs_day`), and `MIGRATION_3_4` (`bedtime_minutes`, `wake_time_minutes` on `daily_checkins`). All 4 historical Room schemas are committed under `core/database/schemas/` and verified by dedicated SQL migration tests. `fallbackToDestructiveMigration()` is never used.
- **Preferences (`UserPreferencesRepository`):** Backed by Jetpack DataStore Preferences (`1.3.0`) with `ReplaceFileCorruptionHandler { emptyPreferences() }` for safe local settings persistence (including the optional saved `calendarIcalFeedUrl` preference).

---

## 5. Google Calendar Import Pipeline (`:core:model` + `:app`)

Calendar import keeps all RFC 5545 parsing, URL/SSRF validation, classification, and deduplication pure-JVM in `:core:model` while isolating Android I/O behind Hilt-bound interfaces in `:app` (`AppModule`) running strictly on `Dispatchers.IO`:

- **Pure-JVM Core (`:core:model/.../calendar/`):**
  - `IcsCalendarParser` — Zero-dependency RFC 5545 parser (line unfolding, text unescaping, `X-WR-CALNAME`, `VALARM` isolation, `STATUS:CANCELLED`, IANA + Windows `TZID`s, bounded `RRULE` + `EXDATE` + `RECURRENCE-ID`), `.zip` extractor with ZIP-slip & cumulative 15 MB checks, and strict HTTPS/SSRF URL validator (`validateAndNormalizeIcalUrl`).
  - `CalendarImportPlanner` — Deterministic classifier (`1 min–16 h` past timed blocks → `STUDY_SESSION`, upcoming EN/VI exam/milestone keywords → `D_DAY_GOAL`, general events → `TODO`), longest-match Subject resolver, and multi-signal deduplicator (`[gcal:<12-hex>]` session markers, ±2 min session windows, day+title matching).
- **Android I/O & UI (`:app/.../calendar/` & `:app/.../feature/calendar/`):**
  - `CalendarDeviceSource` / `AndroidDeviceCalendarReader` — On-demand `READ_CALENDAR` reader over `CalendarContract.Calendars` and natively expanded `CalendarContract.Instances` with UTC-midnight-to-local all-day date normalization.
  - `CalendarUrlSource` / `HttpsIcalUrlFetcher` — Strict `HttpsURLConnection` downloader (`instanceFollowRedirects = false`, max 3 re-validated hops, 15 MB `readStreamBounded` cap, zero background jobs).
  - `CalendarImportViewModel` & `CalendarImportScreen` — Full-screen 3-step Apple-calm wizard (`SOURCE` → `PREVIEW` → `COMPLETE`) reachable from **Settings → System** and **Studio → Data Portability**, guarding against all-day/zero-duration/`>16h` session commits and refreshing Glance widgets after Room persistence.

---

## 6. Real-Hardware Compose Performance Architecture

Every rendering and composition choice is tuned for locked 120Hz responsiveness (`<= 8.33 ms` frame budget) on mid-range and flagship Android GPUs:

- **Compose Compiler Stability Config:** Both `:app` and `:core:designsystem` pass [`compose_compiler_config.conf`](../compose_compiler_config.conf) into the Compose compiler, marking `com.nibanus.studytracker.core.model.**`, immutable timer snapshot/event types, and `java.time.*` / `java.util.Locale` as stable for strong skipping.
- **Bundled Baseline Profile:** [`app/src/main/baseline-prof.txt`](../app/src/main/baseline-prof.txt) (223 ART profile rules) is packaged via `androidx.profileinstaller` (`1.4.1`) and generated on-device by `:benchmark`'s `BaselineProfileGenerator` to accelerate cold start and critical scroll/navigation paths.
- **Single-Pass Root Background:** [`MainActivity`](../app/src/main/kotlin/com/nibanus/studytracker/MainActivity.kt) clears the DecorView window background (`window.setBackgroundDrawable(null)`) once Compose paints `palette.ground`, eliminating a redundant full-screen fill on every frame.
- **Placement-Only `Modifier.tabVisibility` & Tab-Scoped Collection:** [`MainShell.kt`](../app/src/main/kotlin/com/nibanus/studytracker/ui/MainShell.kt) keeps visited tabs warm without recomposing or re-measuring on tab switches (`< 1 ms` warm switches), omitting hidden tabs from placement, drawing, and hit-testing, while pausing `StateFlow` collection for off-screen tabs.
- **Analytic Shapes & Zero Backdrop Blur on Scroll Surfaces:** `StudyTrackerShapes` uses hardware-fast analytic `RoundedCornerShape` (`Outline.Rounded`) and `drawStudySquircle` uses `DrawScope.drawRoundRect` — avoiding Skia OpenGL Bezier stencil masks and software shadows. `FrostedSurface` defaults to zero-jank Satin Translucent Glass (`enableLiveBackdropBlur = false`) and `AgslSurfaceEffects` is off by default.
- **Single-Canvas Data Visualizations:** Dense analytical views bypass composable-per-cell node trees by rendering inside `drawWithCache` / `Canvas`:
  - `MonthlyChronicleSpreadCanvas` (`app/.../feature/insights/MonthlyChronicleCard.kt`) — full 31-day Hobonichi-style spread with pre-measured text layouts and direct vertical tap hit-testing
  - `ContinuousTimelineCanvas` (`app/.../feature/timeline/ContinuousTimelineCanvas.kt`) — zoomable 24-hour continuous timeline with gesture scrubbing
  - `HabitHeatmapCanvas` (`app/.../feature/habits/HabitHeatmapCanvas.kt`) — 12×7 contribution grid rendered in `< 0.3 ms` via cached analytic `drawRoundRect`
  - `ContributionHeatmapCanvas` (`app/.../feature/insights/ContributionHeatmapCanvas.kt`) — multi-month study intensity matrix with scrub inspection
  - `SandMandalaCanvas` (`app/.../feature/timer/SandMandalaCanvas.kt`) — kinetic Sisyphus sand-marble visualization painted incrementally onto a reusable `512×512` offscreen `Bitmap`/`ImageBitmap` buffer (`~4Hz` awake, `1Hz` reduced motion, `0Hz` paused) instead of re-stroking thousands of historical curve segments per frame.

---

## 7. Deep-Dive Planning Specifications

Original design, architecture, analytics, craft, and physical-device QA specifications live under [`docs/plan/`](plan/):

- [`00-master-plan.md`](plan/00-master-plan.md) — Executive vision, SLAs, anti-bloat manifesto, and system overview
- [`01-product-spec.md`](plan/01-product-spec.md) — Product scope, non-goals, feature parity matrix, and user journeys
- [`02-architecture-android.md`](plan/02-architecture-android.md) — Android systems blueprint, timer engine design, permissions policy, and 120Hz budget
- [`03-design-system-ux.md`](plan/03-design-system-ux.md) — Typography (`tnum`), OLED surface hierarchy, adaptive navigation, spring physics, and haptic grammar
- [`04-analytics-themes.md`](plan/04-analytics-themes.md) — Deterministic statistical formulas, rollup schemas, open data portability, and `ThemeSpecV1` OKLCH engine
- [`05-ui-ux-craft-upgrade.md`](plan/05-ui-ux-craft-upgrade.md) — Flagship UI/UX craft and visual polish specification
- [`06-device-qa-runbook.md`](plan/06-device-qa-runbook.md) — Physical-device ADB QA, local release signing, Macrobenchmark, and Baseline Profile regeneration runbook
