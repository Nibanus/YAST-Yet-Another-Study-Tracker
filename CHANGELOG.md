# Changelog

All notable changes to **Yet Another Study Tracker (YAST)** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [Unreleased]

### Added
- **Google Calendar Import (Phone Calendar, HTTPS iCal URL & `.ics`/`.zip`):**
  - Full-screen Apple-calm **Import from Calendar** flow (`CalendarImportScreen` & `CalendarImportViewModel`) accessible from **Settings → System → Import from Calendar** and **Studio → Data Portability → Import from Calendar**.
  - **Phone Calendar Import (`DeviceCalendarReader`):** Reads calendars and natively expanded recurring instances from Android `CalendarContract` on `Dispatchers.IO` using optional on-demand `READ_CALENDAR` permission, normalizing UTC-midnight all-day bounds into the user's local `ZoneId`.
  - **HTTPS iCal Feed Import (`HttpsIcalUrlFetcher`):** Fetches Google Calendar secret iCal links (`https://` / `webcal://`) strictly on user request with `android:usesCleartextTraffic="false"`, SSRF/private-IP blocking, bounded redirect re-validation (max 3 hops), a hard `15 MB` streaming ceiling, and optional saved-feed URL persistence in DataStore.
  - **Zero-Dependency RFC 5545 Parser & `.zip` Extractor (`IcsCalendarParser`):** Supports `.ics` and Google Calendar `.zip` exports via Android SAF (`OpenDocument`) with line unfolding, text unescaping, `X-WR-CALNAME`, `VALARM` isolation, `STATUS:CANCELLED` filtering, IANA & Windows `TZID` resolution, bounded `RRULE` (`DAILY`/`WEEKLY`/`MONTHLY`/`YEARLY`) + `EXDATE` + `RECURRENCE-ID`, and ZIP-slip protection.
  - **Smart Preview, Classification & Deduplication (`CalendarImportPlanner`):** Auto-classifies past timed events (`1 min–16 h`) as Study Sessions, upcoming EN/VI exam & milestone keywords as D-Day Goals, and general events as Todos; auto-matches active Subjects; deduplicates via `[gcal:<shortHash>]` session notes, ±2 min session overlap, and day+title matching; and commits atomically via Room + Glance widget refresh.
- **Hobonichi-Style Monthly Chronicle Spread & Room v4 Sleep Clock Times:**
  - Dedicated `1–31` **Monthly Chronicle** spread in the `Insights` tab featuring `Study | Sleep` dual-axis duration bars, Bedtime & Wake clock-time dot-line curve, 1-line daily notes, and a habit/study mini-block strip.
  - Tap-any-day check-in sheet with tactile Bedtime & Wake clock pickers (`DailyCheckInSheet`) and automatic midnight-wrapping sleep duration calculation.
  - Explicit non-destructive Room migration `MIGRATION_3_4` adding nullable `bedtime_minutes` and `wake_time_minutes` columns to `daily_checkins`, updating JSON portability archives to `StudyTrackerExportV1` (`schemaVersion = 4`).
- **Dedicated Habits Tab & Expanded Glance Widgets (Room v3):**
  - Top-level `Habits` tab with flexible `1–7 days/week` targets, weekday schedule masks, multi-count (`1..12` stepper) daily goals, a 7-day interactive completion strip, and 12-week OKLCH habit heatmaps (`HabitHeatmapCanvas`).
  - Three new Jetpack Glance home screen widgets: **Monthly Calendar** (`YAST · Study Calendar`), **Study Totals Pill** (`YAST · Study Totals`), and **Habit Tracker** (`YAST · Daily Habits`) — bringing the total widget suite to 6.
  - Explicit non-destructive Room migration `MIGRATION_2_3` adding `habits` and `habit_logs` (22 total Room tables) with `index_habit_logs_day`.
  - Vietnamese (`values-vi`) string resources for widgets and UI chrome.
- **YAST v1.5 — Flowtime, Real Public-Domain Audio, Flip Clock & Offline Power:**
  - Renamed application to **Yet Another Study Tracker (YAST)** and permanently locked 100% personal offline-only solo scope.
  - **Flowtime** (`FLOWMODORO`) earned-break ratio timing mode replacing Pomodoro in active UX (alongside `Stopwatch` and `Countdown`; legacy Pomodoro rows remain backward-compatible in SQLite).
  - 7 genuine Public Domain acoustic recordings (`0.891 MB` total `.ogg` library: 4 seamless ambient study backgrounds + 3 interval cues) plus Android SAF local custom audio import (`CustomAudioImporter`, `.mp3`/`.ogg`/`.wav`/`.m4a`/`.flac` up to 30 MB).
  - **Mechanical Split-Flap** timer face, incremental **Sand Mandala** focus canvas, and time-locked **Break 2048** mini-game.
  - Forgiving Streaks, Weekly Consistency %, **Living Session Mosaic**, Sleep/Energy correlation cards, and deterministic **Chapter Schedule** planner.
  - Custom photo wallpapers in Theme Studio, Android Quick Settings Tile (`YastQuickTimerTileService`), and WorkManager + Android SAF scheduled auto-backup (rotating the last 7 `.motbackup` archives).
  - Explicit non-destructive Room migration `MIGRATION_1_2` adding `focus_feel` to `study_sessions` plus `daily_checkins` and `custom_sounds`.

### Changed
- **Manifest Permissions Surface (`9` Declared / `9` CI-Blocked):** Added `INTERNET` (strictly user-initiated HTTPS-only iCal feed import with `android:usesCleartextTraffic="false"`, zero telemetry/trackers/background sync) and optional on-demand `READ_CALENDAR` (Phone Calendar import), while keeping all 9 invasive OS/storage permissions permanently blocked by `:app:verifyManifestPermissions`.
- **Apple-Calm Redesign:** Rebuilt Settings into a calm full-screen hierarchy, decluttered Theme Studio into 3 focused tabs with progressive-disclosure sheets, and refined tonal surface spacing and contrast across dark and light palettes.
- **Real-Hardware Rendering Performance Pass (Snapdragon 680 / Adreno 610):** Eliminated Skia OpenGL stencil, blur, runtime shader, and overdraw jank by migrating surface clipping to analytic rounded corners, removing root backdrop blur on scrolling lists, and adopting single-pass root rendering (`window.setBackgroundDrawable(null)`).

### Fixed
- Populated all Material 3 typography slots with `.sp` `letterSpacing` (replacing `.em`) to prevent `OutlinedTextField` `TextStyle.lerp` crashes.

---

## [1.0.0] — Initial Architecture & Core Milestones

### Added
- **Monotonic Timer Engine & Room WAL Foundation (`:core:timer`, `:core:database`, `:core:model`):**
  - 6-module native Android scaffold (`:app`, `:core:model`, `:core:database`, `:core:timer`, `:core:designsystem`, `:benchmark`) targeting Android 12–16 (`minSdk 31`, `compileSdk 36`, `targetSdk 36`).
  - Room SQLite WAL persistence with RFC 9562 UUIDv7 keys, DST-safe `DayBoundarySplitter` (default `00:00` midnight, configurable up to `06:00`), and precomputed zero-drift analytics rollup tables (`active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, `daily_duration_buckets`, `rollup_metadata`).
  - Monotonic `SystemClock.elapsedRealtime()` timer engine with 60s WAL heartbeats, `BOOT_COUNT` reboot/process-death recovery, `TimerForegroundService` (`specialUse`), and Android 16 Promoted Live Updates.
  - CI-enforced Gradle manifest guard (`verifyManifestPermissions`) auditing both debug and release merged manifests against 10 forbidden network/invasive permissions.
  - Draggable `LivingChronometerCapsule` ↔ full-screen Focus Mode transition with `Swiss Minimalist`, `Chronometer Ring`, and burn-in-safe `Calm OLED Dim` timer faces.
- **Planner, 24h Timeline & Initial Glance Widgets:**
  - Subject / Sub-Topic / Tag taxonomy, Subject-linked Todos with weekday recurrence and explicit *"Yesterday's Unfinished"* rollover, D-Day goals, and Rest Days.
  - Pinch-zoom continuous 24h Timeline + YPT `24×6` 10-minute proportional grid toggle with manual session Add / Edit / Trim / Split / Delete and atomic rollup recomputation.
  - Non-intrusive OEM battery optimization reliability check and initial Jetpack Glance widgets (`YAST · Quick Timer`, `YAST · Today`, `YAST · Consistency Strip`).
- **Deterministic Insights, Live OKLCH Theme Studio & Open Data Portability:**
  - Apple-Health-style `Overview` analytics (`ConicalActivityRing`, Hamilton 100% subject shares, rolling `SMA-7` / `SMA-30` momentum, 16-week contribution heatmap, Focus Quality metrics, D-Day daily-pace readout).
  - Live OKLCH Theme Studio with 6 WCAG AA starter themes (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*), automatic contrast solver, Material You Dynamic Color opt-in, `.mottheme.json` files, and compact CRC32-checked `MOT1:` share codes.
  - Local open data export & atomic restore via Android SAF: RFC 4180 CSV, full JSON archive, raw SQLite (`VACUUM INTO`), and SHA-256 verified `.motbackup` ZIP archives.
- **v1.0 Ship Hardening & Performance Verification (`:benchmark`):**
  - Bundled `baseline-prof.txt` Baseline Profile and Macrobenchmark startup/scroll/scrub test suites.
  - Adaptive `WindowSizeClass` navigation (Compact bottom bar → Expanded rail / two-pane), TalkBack accessibility, Reduced Motion support, 72-hour soak test coverage, and seeded 3-year analytics stress suite.

[Unreleased]: https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/commits/main
[1.0.0]: https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/commits/58232ae
