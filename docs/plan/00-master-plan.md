# 00 — Master Plan: Yet Another Study Tracker (YAST) (`com.nibanus.studytracker`)

> **Status:** Locked & Approved — 100% Personal Offline-Only Solo Instrument *(App Blocking, Server Sync, Cloud Backend & Social Rooms Permanently Cut; All 6 Decisions Locked)*  
> **App Identity:** `Yet Another Study Tracker` (**`YAST`**) · `applicationId = "com.nibanus.studytracker"` *(retained unchanged for seamless in-place local DB updates)*  
> **Workspace:** `d:\MyOwnTimer`  
> **Target Platform:** 100% Native Android (`compileSdk = 36`, `targetSdk = 36`, **`minSdk = 31`** / Android 12+ · Kotlin + Jetpack Compose + Room SQLite WAL + Jetpack Glance — Single Clean Build Variant)  
> **Companion Specifications (Audited, Reconciled & Locked):**
> - [01-product-spec.md](file:///d:/MyOwnTimer/docs/plan/01-product-spec.md) — Product Vision, Zero-AI & Zero-App-Blocking Manifesto, YPT Parity Matrix, Phased Scope & User Journeys
> - [02-architecture-android.md](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md) — Windows Dev Audit, Native Tech Stack, 6-Module Layout, 18-Table Room Schema, Monotonic Timer Engine, Zero Invasive Permissions Policy & 120Hz Performance Plan
> - [03-design-system-ux.md](file:///d:/MyOwnTimer/docs/plan/03-design-system-ux.md) — Operate-Mode Design System, Typography (`tnum`), OLED Surface Hierarchy, 4-Tab Navigation, Living Chronometer Capsule Morph, Spring Physics & Haptic Grammar
> - [04-analytics-themes.md](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md) — Deterministic Statistical Formulas, `<50ms` Rollup Queries, 120Hz Custom Canvas Charts, Open Data Portability, `ThemeSpecV1` OKLCH Engine & 6 Curated Starter Themes

---

## 1. Executive Vision & Non-Negotiable Principles

### 1.1 Product Vision
Build a **flagship native Android study-timer and analytics instrument** (**Yet Another Study Tracker**, or **YAST**) that preserves everything that made YPT (Yeolpumta) indispensable—subject-level timing, 24-hour / 10-minute visual timelines, calm distraction-free Focus Mode, deep study analytics, and shareable aesthetic themes—while ruthlessly eliminating ads, AI bloat, cloud/server dependency, social rooms and leaderboards, invasive OS app-blocking permissions, sync stalls, background timer kills, and sluggish navigation.

The bar is **Apple-caliber physical craft translated authentically onto native Android**: instant cold launch, locked 120Hz interruptible spring physics, frame-synced `VibrationEffect.Composition` haptics, optical tabular typography (`tnum`), smear-free OLED surfaces, and mathematically incorruptible offline-first time tracking.

### 1.2 Non-Negotiable Quality SLAs
| Metric | Hard Target | Verification Gate |
|---|---|---|
| **Cold Start to Interactive Today** | **`< 300 ms`** (`< 1.0 s` app-icon tap to active ticking timer) | `:benchmark` Macrobenchmark (`StartupTimingMetric` w/ Baseline Profile) |
| **Tap-to-Timer Response** | **`< 16 ms`** (optimistic RAM state + same-frame haptic) | Perfetto frame trace (`ACTION_UP` → visual/haptic frame) |
| **120Hz Rendering Budget** | **`<= 8.33 ms`** P99 frame time (UI thread `< 4.0 ms`) | `FrameTimingMetric` during subject fling, capsule morph & 5s chart scrub |
| **Analytics Cold Open (3+ yrs)** | **`< 50 ms`** (`~25–38 ms` budget on `11,000` sessions / `25,000` segments) | Seeded 3-year Room + Compose `drawWithCache` benchmark |
| **Timer Integrity** | **Zero** lost seconds across Doze/OEM kills/DST; **zero** phantom overnight logs | 72-hour physical-device soak test + reboot & day-reset split tests |
| **Offline Autonomy & Privacy (Permanent)** | **Zero `INTERNET` permission forever**, zero cloud/server backend, & **zero invasive special-access permissions** | Automated CI merged `AndroidManifest.xml` guard (`verifyManifestPermissions`) |
| **Release APK Size (v1.0)** | **`< 12 MB`** (`arm64-v8a` split, R8 Full Mode) | Gradle APK Analyzer |

### 1.3 Strict Anti-Bloat & Craft-Floor Manifesto (Permanent Non-Goals)
1. **Zero AI / LLM Bullshit:** No AI study coaches, motivational blurbs, auto-planners, chat assistants, bundled ML weights, or sparkle (`✨`) icons. Every insight and forecast is **100% deterministic, auditable math**.
2. **Zero Ads, Virtual Currencies, or Guilt Loops:** 100% Free / Personal / Open-Source — no billing SDKs, no startup ads, no "Flames" / coin grinding, no paywalled themes or data exports, no punishing unbroken-streak popups (Humane Rest Days are first-class).
3. **100% Personal, Offline-Only Forever (Zero Servers / Zero Cloud Sync / Zero Social Rooms):** Launch straight into usable subjects on Frame 1; local SQLite WAL is permanently the sole source of truth with **zero `INTERNET` permission forever**. No accounts, no server sync, no cloud backends, no social study rooms, and no leaderboards—data portability is handled exclusively via local files (CSV, JSON, `.motbackup`, raw `.sqlite`) over Android SAF.
4. **Zero App Blocking / Zero Invasive Babysitting Permissions:** YPT's "Allowed Apps" / OS-level app blocking is **permanently cut** — pure timer, analytics, and themes with a single clean build variant and zero Accessibility, Usage Access, Display-Over-Apps, or installed-app-scanning permissions.
5. **Zero Visual Slop:** No fake iOS skinning (authentic Material 3 structure + Predictive Back + edge-to-edge insets), no eyebrows above headings, no nested cards, no one-sided accent stripes on rounded rows, and **no backdrop blur inside scrolling lists or modal bottom sheets**.

---

## 2. Canonical Architecture & Design Summary

### 2.1 Technology Stack & Lean 6-Module Architecture
- **Stack Decision ([02 §2](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md)):** **100% Native Kotlin + Jetpack Compose + Room (SQLite WAL) + Jetpack DataStore + Hilt (KSP) + Jetpack Glance + Haze (`RenderEffect`/AGSL)**. Beats Flutter and React Native decisively on `<300ms` cold start, `<15 MB` Foreground Service RSS, direct `VibrationEffect.Composition` haptics, native `RenderEffect`/AGSL frosted surfaces, Android 16 Promoted Live Updates, and zero-bridge Glance widgets.
- **SDK Targets & Single Build Variant:** `compileSdk = 36`, `targetSdk = 36` (Android 16), **`minSdk = 31` (Android 12+ only)**. Dropping API 26–30 legacy compat branches makes native GPU `RenderEffect` blur, `VibratorManager`/`VibrationEffect.Composition` (still querying `areAllPrimitivesSupported()` for hardware motor capability), Material You Dynamic Color, and Android 12+ `SplashScreen` baseline on **100% of supported devices** (keeping Reduce Transparency / Power Save / Low-RAM graceful fallbacks for blur, `POST_NOTIFICATIONS` on API 33+, `POST_PROMOTED_NOTIFICATIONS` on API 36+, and `SCHEDULE_EXACT_ALARM` check on API 31+). **Single clean Gradle build variant** (identical binary for GitHub Releases and Google Play).
- **Dependency Pin Policy:** Latest mutually compatible stable versions (`AGP`, `Kotlin 2.x`, `KSP`, `Hilt`, `Compose BOM`, `Room 2.x`, `Glance 1.x`, `Haze`, `WorkManager 2.x`, `kotlinx.serialization`, `ProfileInstaller`/`Macrobenchmark`) are resolved and pinned in `gradle/libs.versions.toml` directly from live Google Maven & Maven Central during **Phase 0 scaffold** — never hardcoded from unverified speculative versions.
- **Lean 6-Module v1.0 Graph ([02 §3](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md)):**

```mermaid
flowchart LR
    app[":app<br/>com.nibanus.studytracker<br/>UI packages (timer, analytics,<br/>planner, themes), Glance Widgets,<br/>FGS, Receivers (single build variant)"]
    bench[":benchmark<br/>Macrobenchmark &<br/>Baseline Profiles"]
    timer[":core:timer<br/>TimerEngine, Clocks,<br/>Boundary Splitter, Reboot Recovery"]
    db[":core:database<br/>18-Table Room WAL,<br/>RollupRebuilder, Backup/Export"]
    ds[":core:designsystem<br/>ThemeSpecV1, OKLCH, Springs,<br/>Haptics, Haze (<=20dp)"]
    model[":core:model<br/>Pure JVM Kotlin Models<br/>& Deterministic Math"]

    app --> timer & db & ds & model
    bench -.-> app
    timer --> db & model
    db --> model
    ds --> model
```

### 2.2 Local-First Data, Bulletproof Timer Engine & Zero Invasive Permissions
- **18 Physical Room `@Entity` Tables (`StudyTrackerDatabase`, [02 §4](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md), [04 §1.6](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md)):**
  - **11 Core / Planning Entities:** `subjects` (incl. `daily_goal_sec`, `weekly_goal_sec`, `color_slot_index 0..11`), `sub_topics` (1-level child), `tags` (cross-cutting), `todos` (incl. `sub_topic_id`, 7-bit `recurrence_mask`), `study_sessions` (UUIDv7 PK, `sub_topic_id`, `todo_id`, `overtime_ms`, `split_group_id`), `session_pauses`, `active_timer_state` (singleton crash/reboot checkpoint), `active_session_pauses`, `dday_goals`, `rest_days`, `themes` (`ThemeSpecV1` JSON + `wallpaper_hash`).
  - **2 Many-to-Many Join Tables:** `session_tags`, `dday_goal_subjects`.
  - **5 Precomputed Zero-Drift Analytics Rollups:** `active_segments`, `daily_subject_rollups` (incl. `segment_count`, `micro_under_10_ms`), `hourly_activity_rollups` (PK `(study_day_key, hour_of_day, subject_id)` + `deep_work_ms_25m`), `daily_duration_buckets`, and `rollup_metadata`. All use standard Room `@Entity(primaryKeys = [...])`.
  - **Atomic Re-Aggregation:** Every session stop/edit/split/delete atomically recomputes ONLY the 1–2 affected `study_day_key`s (`<1.5ms`), preserving cross-boundary continuity across `split_group_id` so late-night studiers crossing midnight (or a custom reset hour) are never falsely fragmented.
- **Monotonic Timer & Android 15/16 FGS Safety ([02 §5](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md)):**
  - Elapsed duration is computed purely from `SystemClock.elapsedRealtime()` (immune to NTP/DST/clock shifts), anchored with wall-clock UTC + `Settings.Global.BOOT_COUNT` + `ACTION_SHUTDOWN` + 60s WAL heartbeats.
  - **Day-Reset Boundary:** Default **`00:00` midnight (`day_reset_minutes = 0`)**, configurable `00:00–06:00` (`0..360` in 30m steps) for late-night studiers; minimum session discard threshold default **`15s`**; pause merge grace default **`15s`**.
  - Runs in `TimerForegroundService` (`foregroundServiceType="specialUse"`, defensive `onTimeout()`, zero-polling native chronometer notification; Android 16 `setRequestPromotedOngoing(true)` using `setColor()` with NO `setColorized(true)` and NO custom `RemoteViews`).
  - `BootRecoveryReceiver` strictly updates Room and posts a standard recovery notification — **never** calls `startForegroundService()` from `BOOT_COMPLETED`.
- **Zero Invasive Permissions Policy ([02 §6](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md)):**
  - Minimal auditable manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` (API 33+ opt-in), `POST_PROMOTED_NOTIFICATIONS` (API 36+), `RECEIVE_BOOT_COMPLETED`, `VIBRATE`, and `SCHEDULE_EXACT_ALARM` (graceful `setAndAllowWhileIdle` fallback on API 31+ if revoked).
  - **CI-Guarded Prohibitions (`verifyManifestPermissions`):** **Permanently zero `INTERNET`**, zero `USE_EXACT_ALARM`, zero storage permissions (exports use Android SAF), and **permanently zero** invasive babysitting/surveillance hooks (`AccessibilityService`, `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, `<queries>` app scanning).

### 2.3 Design System, Signature Motion, Analytics & Theme Engine
- **Navigation & Signature Interaction ([03 §3](file:///d:/MyOwnTimer/docs/plan/03-design-system-ux.md)):** 4 top-level tabs (**`Today`**, **`Timeline`**, **`Insights`**, **`Studio`**) adapting seamlessly across `WindowSizeClass` (NavBar → NavRail → 2-pane tablet + Foldable Tabletop Focus Mode). Anchored by the **Living Chronometer Capsule** floating `10dp` above the bottom bar that morphs 1:1 via `SharedTransitionLayout` into **Active Focus Mode** with velocity-seeded interruptible springs (`SpringPress` through `SpringExitFast`), Predictive Back, and `graphicsLayer`-only Track Phase.
- **Visual Craft & OLED Engineering ([03 §2](file:///d:/MyOwnTimer/docs/plan/03-design-system-ux.md), [04 §2](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md)):**
  - Mandatory `fontFeatureSettings = "tnum, lnum"` on every live timer and metric; `sp` typography verified up to `1.5×` font scale.
  - **Smear-Free Default Dark Ground:** *Obsidian Studio* uses **`#090A0D`** on scrolling surfaces (eliminating 120Hz OLED black-smear), dropping to true **`#000000`** in static Focus Mode / Calm OLED Dim or when the user enables `oledTrueBlack`.
  - **Hard `<= 20.dp` Blur Budget (`minSdk = 31` Native `RenderEffect` Baseline):** GPU `RenderEffect`/AGSL frosted glass is baseline on 100% of supported devices and restricted exclusively to **3 bounded floating chrome surfaces** (Living Chronometer Capsule, Bottom Nav Bar/Rail Dock, Floating Chart Inspection Tooltip) — never inside `LazyColumn` cards or modal bottom sheets — gracefully falling back to crisp zero-blur translucent/solid fills only under Low-RAM, Power Save, or Reduce Transparency / High Contrast.
  - **Burn-in-Safe Calm OLED Dim Mode:** Auto-engages after **`60s`** (`Off/30s/60s/2m`), user-tunable `dimTextLuminance` (`0.15–0.45`, default `0.28`) + optional Night Amber tint, deterministic `60s` minute-rollover orbital pixel drift within **`±12dp` X / `±16dp` Y** (`1px/120s` under Reduced Motion), optional `Hide Seconds` (`1/60Hz` redraws), and accidental-tap-safe wake.
  - **Tactile Haptics ([03 §6](file:///d:/MyOwnTimer/docs/plan/03-design-system-ux.md)):** Clean 2-tier motor-capability router on `VibratorManager` (`minSdk = 31` baseline): `VibrationEffect.Composition` LRA primitives when `areAllPrimitivesSupported()` passes → crisp `HapticFeedbackConstants` fallback on non-LRA motors across 13 interactions; chart scrub uses `8dp` slop, `1.25×` axis lock, and `PRIMITIVE_LOW_TICK (0.35f)` throttled at `>= 24ms`.
- **6 Canonical Curated Starter Themes & 5 Timer Faces ([04 §2.3–2.5](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md)):**
  - **6 Starter Themes (v1.0):** *Obsidian Studio* (default dark), *Alabaster Paper* (default light), *Kyoto Washi* (warm botanical daylight), *Braun 1968* (industrial adaptive light/dark), *Midnight Library* (warm low-blue nocturnal walnut/brass), *Nordic Frost* (glacier frosted adaptive light/dark) — plus orthogonal **Material You Dynamic Color** toggle (`OFF | ACCENT_ONLY | FULL_TONAL`, baseline on API 31+) and **12-slot** OKLCH WCAG AA subject palette.
  - **5 Timer Faces:** *Swiss Minimalist*, *Chronometer Ring*, *Calm OLED Dim* (**v1.0**); *Mechanical Split-Flap*, *Editorial Vertical* (**v1.5**).
  - **Theme Studio Layout:** Live 42% swipeable 3-card preview (`Today | Focus | Insights`) with press-and-hold Compare Original + live WCAG AA badge (`Auto-Fix`), over 5 tabs: `Presets | Surfaces | Colors | Type | Clock`.

---

## 3. Reconciled Phased Delivery Plan

```mermaid
flowchart LR
    P0["Phase 0<br/>Win Toolchain &<br/>6-Module Scaffold"] --> P1["Phase 1<br/>Vertical Slice:<br/>Timer + Room + UI"]
    P1 --> P2["Phase 2<br/>YPT Parity:<br/>Timeline, Planner & Widgets"]
    P2 --> P3["Phase 3<br/>Deterministic Analytics<br/>+ Theme Studio + Export"]
    P3 --> P4["Phase 4<br/>120Hz Polish, Profiles<br/>& 72h Device Soak"]
    P4 --> V15["v1.5 Power (Offline Solo)<br/>Flowmodoro, Circadian,<br/>Wallpapers, QR, SAF Auto-Backup"]
```

### Phase 0 — Windows Android Toolchain Bootstrap & Clean Scaffold
*Workspace audit ([02 §1](file:///d:/MyOwnTimer/docs/plan/02-architecture-android.md)) confirmed Windows 11 Home (i5-12400F, 15.8 GB RAM, 250+ GB free, active VBS) has Git/winget/scoop/VS Code installed, while JDK 21, Android SDK, and ADB are missing.*

- **Deliverables:**
  1. Install **JDK 21** + **Android SDK** (`platform-tools`, `platforms;android-36`, latest `build-tools;36.*`), set persistent User `JAVA_HOME` & `ANDROID_HOME`/`ANDROID_SDK_ROOT` (prepending Android SDK `platform-tools` ahead of unrelated `WOMic\adb.exe`), and verify USB/Wireless ADB connectivity to the target **physical 120Hz Android phone**.
  2. `git init -b main` in `d:\MyOwnTimer`, add `.gitignore`, configure `gradle.properties` (`-Xmx3072m -XX:MaxMetaspaceSize=768m`, `org.gradle.workers.max=6`, Compose Strong Skipping, R8 full mode).
  3. Resolve and pin the verified compatible stable toolchain matrix (`AGP`, `Kotlin 2.x`, `KSP`, `Hilt`, `Compose BOM`, `Room 2.x`, `Glance 1.x`, `Haze`, `DataStore`, `WorkManager`, `Macrobenchmark`) from live Google Maven / Maven Central into `gradle/libs.versions.toml`.
  4. Scaffold the **6-module project** (`:app` single clean build variant with `com.nibanus.studytracker`, `minSdk = 31`, `verifyManifestPermissions` CI task; `:core:model`; `:core:database`; `:core:timer`; `:core:designsystem`; `:benchmark`) + Gradle Wrapper (`./gradlew`).
- **Exit Gate:** `./gradlew :core:model:test :app:assembleDebug :app:verifyManifestPermissions` + `:benchmark` compilation pass 100% green and install a clean edge-to-edge Obsidian Studio shell on the physical Android device.

### Phase 1 — Vertical Slice: Bulletproof Timer Engine + Obsidian/Daylight UI + Room
*Prove the hardest architectural invariants and `<1s` start-to-tick feel first.*

- **Deliverables:**
  1. `:core:model` + `:core:database`: Implement all **18 physical Room tables** (`StudyTrackerDatabase`, SQLite WAL + tuned pragmas), DAOs, DataStore preferences (`day_reset_minutes = 0` midnight default), and atomic `RollupRebuilder` (`active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, `daily_duration_buckets`, `rollup_metadata`).
  2. `:core:timer`: Implement `TimerEngine` (Stopwatch, Pomodoro w/ Overtime, Countdown), `MonotonicClock` (`elapsedRealtime`), `DayBoundarySplitter` (`00:00` default + configurable `00:30–06:00`, `split_group_id` continuity), 60s WAL heartbeats, `BOOT_COUNT`/`ACTION_SHUTDOWN` reboot recovery (`BootRecoveryReceiver` notification-only), and `TimerForegroundService` (`specialUse`, `onTimeout()`, zero-polling chronometer + Android 16 Promoted Live Update).
  3. `:core:designsystem`: Implement `Obsidian Studio` (`#090A0D` smear-free ground) + `Alabaster Paper` tokens, `tnum/lnum` typography scale, `Spring*` tokens, 2-tier `VibratorManager` `HapticEngine`, and `<= 20.dp` `RenderEffect` `FrostedSurface` (3 chrome surfaces only).
  4. `:app` (`feature/timer`): Build **Today** screen (3 editable starter subjects, 1-tap play & atomic subject switching w/ Undo Snackbar), **Living Chronometer Capsule** ↔ **Active Focus Mode** 1:1 draggable `SharedTransitionLayout` morph, and **Swiss Minimalist** + **Calm OLED Dim** faces (60s auto-dim, `±12dp/±16dp` drift, wake-tap safety).
- **Exit Gate:** Unit tests pass 100% on DST spring/fall-back, midnight & custom `04:00 AM` split continuity, and reboot recovery; cold-start to running timer verified `< 1.0s` on device; zero recomposition of parent screen during 1Hz timer ticks verified via Layout Inspector.

### Phase 2 — YPT-Parity Workflows, 24h Timeline, Planner & Home Screen Widgets
*Complete daily-driver parity so the app can immediately replace YPT — zero invasive permissions required.*

- **Deliverables:**
  1. **Taxonomy & Planner (`feature/planner`):** Full Subject CRUD (12 OKLCH slots, daily/weekly goals, drag-reorder, archive), optional 1-level **Sub-Topics**, cross-cutting **Tags**, **Subject-linked Todos** (weekday recurrence bitmask, 1-tap start-timer-from-todo, explicit *"Yesterday's Unfinished"* rollover tray — never silent cloning), **D-Day Goals** (multi-subject linking + pinned Today badge), and ad-hoc **Rest Day** toggle.
  2. **24h Timeline (`feature/analytics` / `Timeline` tab):** Midnight-default (`00:00–24:00`) & custom day-reset anchored **Zoomable Continuous Timeline** (pinch `36dp–120dp/hr`, pause cutouts) + **10-Minute YPT 24×6 Proportional Color Grid** toggle + manual session **Add / Edit / Trim / Split / Delete** with `<2ms` rollup recomputation.
  3. **OEM Battery Reliability Check:** Non-intrusive Settings screen (plus contextual banner only if an OEM process kill is detected) checking `isIgnoringBatteryOptimizations` and deep-linking manufacturer-specific battery guidance.
  4. **Glance Widgets (`:app/widget`):** **`2×1` Compact Timer Pill** (direct FGS PendingIntent start/pause) and **`4×2` Today Command Center** (daily total, segmented bar, D-Day badge, 3–4 quick-start subjects).
- **Exit Gate:** Manual edits/splits/deletes keep rollups 100% invariant; Glance widgets start/switch timer directly from launcher without Activity flash; zero special-access permissions requested anywhere.

### Phase 3 — Advanced Deterministic Analytics, Theme Studio & Open Data Portability
*Deliver v1.0's signature differentiators beyond YPT.*

- **Deliverables:**
  1. **Deterministic Analytics Hub (`Insights` tab):** Zero-allocation Compose `Canvas` (`drawWithCache` + draw-phase-only scrub state) for Daily / Weekly / Monthly / Yearly breakdowns (Hamilton sum-to-100% rounding), Subject-filterable **Contribution Calendar Heatmap** (Goal-relative & Adaptive Quartile modes), overflow **Daily Progress Rings**, **Focus Quality** (`Median`, `Longest`, `Pauses/hr`, `DWR >= 25m/45m`), **Rolling 7d/30d Momentum** (`SMA_7`, `SMA_30`, `CR_30`, streaks respecting Rest Days), and **D-Day Simple Daily-Pace Readout** — all with `8dp`/`1.25×` touch-scrubbing, non-occluding tooltips, and `PRIMITIVE_LOW_TICK` (`>=24ms`) haptics.
  2. **Theme Studio (`Studio` tab) & `ThemeSpecV1`:** All **6 Canonical Starter Themes** (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*), live 42% swipeable preview (`Today | Focus | Insights`) w/ press-and-hold Compare Original + 30-step Undo/Redo, 5 tabs (`Presets | Surfaces | Colors | Type | Clock`), OKLCH binary-search WCAG AA auto-fixer, **Chronometer Ring** timer face, baseline Material You opt-in (`OFF | ACCENT_ONLY | FULL_TONAL`), and sandboxed `.mottheme.json` + compact **`MOT1:`** text-code import/export.
  3. **Open Data Portability:** RFC 4180 CSV export (`sessions.csv`, `daily_summary.csv`), streaming JSON export (`studytracker-export-v1.json`), and atomic `VACUUM INTO` **`.motbackup` ZIP / raw `.sqlite`** backup & staged `SHA-256` + `PRAGMA quick_check` restore via Android SAF.
- **Exit Gate:** Seeded 3-year benchmark (`11,000` sessions / `25,000` segments) hits **`< 50 ms`** p95 Insights open; automated WCAG AA fuzz test passes 100% across all 6 themes + random accents; export → wipe → restore matches totals & rollups to the exact second.

### Phase 4 — 120Hz Polish, Baseline Profiles & Real-Device Verification (v1.0 Ship)
*Lock in flagship smoothness, accessibility, and zero-regression reliability.*

- **Deliverables:**
  1. **`:benchmark` Module & Baseline Profiles:** Generate bundled `baseline-prof.txt` covering cold start, timer start/morph, Insights scrub, and theme switching; run Macrobenchmark cold-start & frame-timing gates in R8 Full Mode.
  2. **CI Manifest Permission Guard (`verifyManifestPermissions`):** Automated build gate asserting the merged release manifest contains **zero `INTERNET`**, **zero `USE_EXACT_ALARM`**, and **zero invasive app-blocking/surveillance permissions**.
  3. **Real-Device QA Matrix on Physical 120Hz Phone ([03 §7.3](file:///d:/MyOwnTimer/docs/plan/03-design-system-ux.md)):**
     - `Profile HWUI rendering` + Perfetto traces (`P99 <= 8.33ms`, `0` dropped frames during 5s chart scrub).
     - Dark/Light + Pure OLED low-light smear inspection.
     - System `font_scale = 1.3` & `1.5` overflow audit; TalkBack audit (zero 1Hz live-region spam + Canvas virtual semantics); Reduce Motion (`animator_duration_scale = 0`) & Reduce Transparency checks; Adaptive `WindowSizeClass` (landscape Desk Clock, split-screen, tablet).
  4. **72-Hour Reliability Soak Test:** Continuous physical-device test covering screen-off hours, Doze, forced reboot mid-session, midnight & custom day-reset boundary crossings, and rapid subject switching.
- **Exit Gate:** All v1.0 Exit Criteria met; single signed release AAB/APK verified `< 12 MB` with zero `INTERNET` and zero invasive permissions.

---

### Post-v1.0 Roadmap (Strictly Phased, 100% Offline Solo)

| Release | Scope Highlights | Architectural Readiness Baked Into v1.0 |
|---|---|---|
| **v1.5 — Power Mastery (100% Offline Solo)** | • **Flowmodoro** mode (proportional earned breaks)<br>• **Advanced Analytics:** `24×7` Circadian Peak-Focus Matrix, full **D-Day Burn-Up Envelope Forecast Chart**, 7-bin **Session-Length Histogram**, **Subject Balance & Drift**, Shareable Minimalist Summary Cards<br>• **Theme Studio Power:** *Mechanical Split-Flap* & *Editorial Vertical* faces, Gallery Wallpaper + 3-zone Smart Legibility Scrim + OKLab Accent Extraction, scannable QR code theme share/scan, CVD-safe chart hatching<br>• **Workflow & System:** Planned-vs-Actual timeline overlay, planned weekly rest-day schedules, `4×2`/`4×3` Heatmap widget, Quick Settings Tile, CSV/YPT Historical Data Importer, Scheduled Local SAF Auto-Backup | All rollup tables (`hourly_activity_rollups`, `daily_duration_buckets`), `ThemeSpecV1` wallpaper/face fields, `dday_goals` pacing columns, and `Flowmodoro` enum hooks already exist in v1.0 schema — **zero breaking DB rewrite required**. |

> **Permanently Cut Scope (No v2.0 Cloud / Social Track):** Server sync, cloud backends, user accounts, social study rooms, and leaderboards are **permanently removed**. YAST is locked as a **100% personal, offline-only solo study instrument forever** with **zero `INTERNET` permission** enforced by CI (`verifyManifestPermissions`). Moving data across devices happens strictly via user-controlled local `.motbackup` / `.sqlite` / JSON / CSV files over Android SAF.

---

## 4. Top Engineering & UX Risks + Mitigations

| # | Risk | Severity | Concrete Mitigation |
|---|---|---|---|
| **1** | **Android 15/16 Foreground Service Compliance (`specialUse` FGS, `onTimeout()`, & `BOOT_COMPLETED` FGS Restriction)** | High | Declare `FOREGROUND_SERVICE_SPECIAL_USE` with clear subtype + brief Play Console screencast; override `onTimeout()` defensively to flush WAL & stop cleanly; `BootRecoveryReceiver` ONLY updates Room and posts a standard recovery notification (never calls `startForegroundService()` from `BOOT_COMPLETED`); enforce `setColor()` with NO `setColorized(true)` / `RemoteViews` for Android 16 Promoted Live Updates. |
| **2** | **OEM Battery Killers (Xiaomi HyperOS, Samsung One UI, Oppo/OnePlus ColorOS) Killing Long Sessions** | High | Monotonic `SystemClock.elapsedRealtime()` + 60s WAL checkpoints + `BOOT_COUNT` guarantee **zero lost time** even if the OS kills the process; native `setUsesChronometer(true)` eliminates polling wakeups; contextual OEM Reliability Check guides users only when needed. |
| **3** | **120Hz Jank from Blur Overuse, Recomposition on Timer Ticks, or Chart Scrubbing** | High | Hard `<= 20.dp` blur cap on **3 bounded floating chrome surfaces only** (never scrolling items or modal sheets); timer ticks and chart scrubbing read state strictly in leaf nodes / `drawBehind` / `graphicsLayer` (`0` parent recompositions); Compose Compiler stability gate + bundled Baseline Profiles. |
| **4** | **OLED Black-Smear & Desk-Clock Burn-In During Multi-Hour Sessions** | Medium | Default dark scrolling ground uses `#090A0D` (*Obsidian Studio*) to prevent purple pixel-wake smear while keeping static Focus Mode / Calm OLED Dim pure `#000000` with `60s` minute-rollover `±12dp/±16dp` orbital micro-drift, `dimTextLuminance` control, and wake-tap guard. |
| **5** | **Analytics Slowdown or Rollup Drift Over 3+ Years of Edits & Day-Reset Changes** | Medium | Precomputed 5-table rollup architecture (`active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, `daily_duration_buckets`, `rollup_metadata`) with zero-drift affected-day atomic recomputation (`<1.5ms` write, `<50ms` 3-year open) and `split_group_id` continuity preservation. |
| **6** | **Unreadable Custom Themes / Low-Contrast Subject Palettes** | Medium | Deterministic OKLCH binary-search lightness clamping guarantees WCAG 2.1 AA (`>= 4.5:1` text, `>= 3.0:1` fills) across all 12 subject slots, automatic Light/Dark flips, and live `Auto-Fix` badge in Theme Studio. |
| **7** | **Windows Host Dev Friction (No Pre-Installed Android SDK + Active VBS)** | Medium | Phase 0 user-space bootstrap installs JDK 21 + Android SDK cleanly without UAC blocks; cap Gradle `-Xmx3072m` for 15.8 GB RAM; test directly on the **physical 120Hz Android phone via USB/Wireless ADB** (zero VBS/emulator overhead). |

---

## 5. Locked Decisions (Approved)

All 6 planning decisions are **approved and locked** across `00`–`04`:

| # | Decision | Locked Value | Architectural / UX Impact |
|---|---|---|---|
| **1** | **App Display Name & `applicationId`** | **`Yet Another Study Tracker` (`YAST`)** / **`com.nibanus.studytracker`** | Concise **`YAST`** on launcher icon, widget labels (`YAST · Quick Timer`, `YAST · Today`), and notification channels; full name in exports, starter themes, and docs. `applicationId` & Kotlin packages remain `com.nibanus.studytracker` permanently so personal-device installs & local SQLite DB update seamlessly in-place with zero data loss. |
| **2** | **Minimum Android Version (`minSdk`)** | **`minSdk = 31` (Android 12+ only)** | Drops all API 26–30 compat branches. Native GPU `RenderEffect` blur, `VibratorManager`/`VibrationEffect.Composition` (still checking `areAllPrimitivesSupported()` for motor capability), Material You Dynamic Color, and Android 12+ `SplashScreen` are baseline on 100% of supported devices (keeping Reduce Transparency/Power Save/Low-RAM blur fallback, `POST_NOTIFICATIONS` API 33+, `POST_PROMOTED_NOTIFICATIONS` API 36+, and `SCHEDULE_EXACT_ALARM` check on API 31+). |
| **3** | **Default Day-Reset Hour** | **`00:00` midnight (`day_reset_minutes = 0`)** | Configurable `00:00–06:00` (`0..360`) in 30-min steps for late-night studiers; changing later prompts *Apply going forward* vs. *Recompute past history*. |
| **4** | **Flowmodoro Timing** | **v1.5** *(v1.0 = Stopwatch + Pomodoro w/ Overtime + Countdown)* | Keeps v1.0 razor-lean; `FLOWMODORO` enum & schema hooks stay ready for additive v1.5 delivery. |
| **5** | **License, Privacy & Offline Posture** | **100% Free / Personal / Offline-Only Forever** | Zero billing SDKs, zero ads, **permanently zero `INTERNET` permission**, zero server sync / cloud backend, zero social study rooms or leaderboards, smallest possible APK (`< 12 MB`). |
| **6** | **Phase 0 Test Target** | **Physical 120Hz Android phone via USB / Wireless ADB** | Real 120Hz HWUI profiling, genuine linear-motor haptic tuning, true OLED smear/dim validation, and zero VBS/RAM contention on the 15.8 GB Windows 11 host. |
