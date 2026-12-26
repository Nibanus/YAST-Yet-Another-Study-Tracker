# 02 — Android Systems Architecture Blueprint

> **Scope:** Local environment audit, tech stack decision, module layout, local-first Room/SQLite schema, bulletproof timer engine, zero invasive permissions policy, and zero-lag 120Hz performance plan for **Nibanus's Study Tracker** (`com.nibanus.studytracker`, workspace `d:\MyOwnTimer`).
> **Locked Baseline Decisions:** `applicationId = "com.nibanus.studytracker"` · `compileSdk/targetSdk = 36`, **`minSdk = 31` (Android 12+)** · default `day_reset_minutes = 0` (`00:00` midnight, configurable `00:00–06:00`) · Flowmodoro in v1.5 · 100% free/personal/OSS (zero billing SDKs, zero `INTERNET` in v1.0) · physical 120Hz Android phone via USB/Wireless ADB for Phase 0.
> **Core Engineering Mandate:** Offline-first, zero AI/ad/telemetry bloat, `<300ms` cold start, `120fps` (`8.33ms`) interaction smoothness, and mathematically incorruptible time tracking.

---

## 1. Local Windows Development Environment Audit

Audit conducted read-only on the target workstation (`d:\MyOwnTimer`).

### 1.1 Host Hardware & Virtualization Profile

| Dimension | Measured Value | Architectural / Dev Implication |
|---|---|---|
| **OS** | Microsoft Windows 11 Home (64-bit), Build 26100 | Modern Windows 11; supports WHPX and USB/Wireless ADB. |
| **CPU** | 12th Gen Intel Core i5-12400F (6 cores / 12 threads) | Fast parallel Kotlin/Gradle compilation (`org.gradle.workers.max=6`). |
| **RAM** | 15.8 GB total (~9.6 GB free at audit) | Cap Gradle daemon (`-Xmx3072m`) and AVD RAM (`2048–3072 MB`) to avoid swap thrashing. |
| **Disk** | `C:` 290.4 GB free · `D:` 251.2 GB free | Ample space for Android SDK (~6–10 GB), Gradle caches, and AVDs. |
| **Hypervisor / VBS** | `HypervisorPresent=True`, `VBS Status=2` (active), `hvhost` Running, `WinHvPlatform.dll` present (`vmcompute` absent) | **Critical:** Intel HAXM is deprecated and AEHD conflicts with active Windows VBS. For x86_64 Android Emulators, enable **Windows Hypervisor Platform (`HypervisorPlatform`)** OR prefer a **physical 120Hz Android device** over USB/Wireless ADB (zero virtualization overhead, real GPU/haptic/OEM-battery testing). |
| **Workspace** | `d:\MyOwnTimer` — empty directory, `IsGitRepo: False` | Needs `git init` and `.gitignore` before scaffolding project files. |

### 1.2 Installed Tools vs. Missing Prerequisites

| Tool / Component | Status | Exact Version / Path Found | Required? |
|---|---|---|---|
| **Git** | Installed | `2.54.0.windows.1` (`C:\Program Files\Git\cmd\git.exe`) | Yes (init repo) |
| **Package Managers** | Installed | `winget v1.30.320`, `scoop v0.6.0` (`main` bucket) | Yes (fast reproducible setup) |
| **Node.js / npm** | Installed | `node v26.14.0`, `npm 11.21.3` (via Scoop) | No (not used for native Android) |
| **Python** | Installed | `3.14.5` (`%LOCALAPPDATA%\Programs\Python\Python314`) | Optional (asset/benchmark scripts) |
| **Utilities** | Installed | `7zip 26.01`, `ripgrep 15.1.0`, `fd 10.4.2`, `jq 1.8.1`, `resvg 0.47.0`, `imagemagick 7.1.2-22` | Helpful (SVG/asset pipelines) |
| **Editors** | Installed | VS Code `1.108.1`, Antigravity | Optional alongside Android Studio |
| **JDK (`JAVA_HOME`)** | **MISSING** | Not installed, not in `PATH`, `JAVA_HOME` unset | **REQUIRED — JDK 21 LTS** (AGP 8.x/9.x + Kotlin 2.x) |
| **Android SDK (`ANDROID_HOME`)** | **MISSING** | `ANDROID_HOME` / `ANDROID_SDK_ROOT` unset; no SDK in `%LOCALAPPDATA%\Android\Sdk`, `C:\Android`, or `D:\Android` | **REQUIRED — API 36 SDK + Build-Tools + Platform-Tools** |
| **ADB (`platform-tools`)** | **MISSING** | Not in `PATH` *(Note: unrelated third-party `C:\Program Files (x86)\WOMic\adb.exe` + `%USERPROFILE%\.android\adbkey` exist; do NOT use WOMic's stale ADB)* | **REQUIRED** (comes with Android `platform-tools`) |
| **Android Studio** | **MISSING** | Not installed | **Strongly Recommended** (bundles JBR 21, Layout Inspector, Perfetto/CPU Profiler, Compose Preview) |
| **Gradle / `kotlinc`** | **MISSING** | Not in `PATH` | **NOT required globally** — repo will commit Gradle Wrapper (`./gradlew`) |
| **Emulators / AVDs** | **MISSING** | No `emulator`, `avdmanager`, or AVDs | Optional — **Physical 120Hz Android phone via USB/Wireless ADB** confirmed as Phase 0 target (AVDs optional for API 31/36 matrix tests) |
| **Flutter / Dart** | **MISSING** | Not installed | **NOT needed** (Native Kotlin stack selected) |

### 1.3 Reproducible Setup Runbook (Windows PowerShell)

**Option A — Recommended Full Setup (Android Studio + CLI SDK):**
1. Install **JDK 21 LTS** and **Android Studio** via `winget`:
   ```powershell
   winget install --id EclipseAdoptium.Temurin.21.JDK -e
   winget install --id Google.AndroidStudio -e
   ```
2. Launch Android Studio once (or install `cmdline-tools`) to populate `%LOCALAPPDATA%\Android\Sdk` with:
   - `platform-tools`
   - `platforms;android-36` (compileSdk / targetSdk)
   - `build-tools;36.0.0`
   - `cmdline-tools;latest`
   - Optional AVD image: `emulator` + `system-images;android-36;google_apis_playstore;x86_64`
3. Set persistent User environment variables:
   ```powershell
   [Environment]::SetEnvironmentVariable("ANDROID_HOME", "$env:LOCALAPPDATA\Android\Sdk", "User")
   # Verify JDK 21 path (or point to Android Studio's jbr if preferred)
   [Environment]::SetEnvironmentVariable("JAVA_HOME", "C:\Program Files\Eclipse Adoptium\jdk-21.0.x-hotspot", "User")
   ```
   Add `%ANDROID_HOME%\platform-tools`, `%ANDROID_HOME%\cmdline-tools\latest\bin`, and `%ANDROID_HOME%\emulator` to User `PATH`.
4. **If running an AVD on this host (Windows 11 Home + active VBS):** Enable **Windows Hypervisor Platform** in an elevated PowerShell (`Enable-WindowsOptionalFeature -Online -FeatureName HypervisorPlatform`) and reboot.
5. **Preferred Daily Test Loop (Physical Android Device):** Enable *Developer Options -> USB Debugging* (or *Wireless Debugging* on Android 11+) and verify with `adb devices -l`. Testing on real 120Hz hardware is essential for validating `VibrationEffect.Composition` primitives, `RenderEffect` GPU cost, and OEM battery management.

---

## 2. Tech Stack Decision

### 2.1 Rigorous 6-Axis Framework Comparison

| Evaluation Axis | **Native Kotlin + Jetpack Compose** | Flutter (Dart + Impeller) | React Native / Expo (New Arch: JSI + Fabric) |
|---|---|---|---|
| **120Hz Spring Physics** | **Best-in-class.** Native `Choreographer` VSYNC lock, `Animatable` + `spring(dampingRatio, stiffness)`, interruptible gestures, `SharedTransitionLayout` morphs, zero bridge hops. Native Android overscroll & fling physics out of the box. | **Strong.** Impeller compiles shaders ahead of time and hits 120Hz reliably via `SpringSimulation`, though native Android scroll/overscroll inertia feels slightly synthetic without manual tuning and Impeller carries higher baseline GPU/RAM overhead. | **Good with caveats.** `Reanimated` worklets run springs on UI thread, but coordinating gestures with live timer state, custom canvas charts, and shared transitions still risks JSI/JS thread desync and dropped frames on mid-range Android devices. |
| **Cold-Start Latency** | **160–260ms TTID** with R8 Full Mode + Baseline Profiles + `AppStartup`. Zero secondary VM boot. Meets `<300ms` budget cleanly. | **380–650ms TTID.** Must initialize Dart VM, Flutter Engine, Impeller Vulkan/GLES context, and asset bundle before frame 1. | **450–800ms+ TTID.** Must boot Hermes JS runtime, load native TurboModules, and evaluate JS bundle before first interactive frame. |
| **GPU Blur / `RenderEffect` & AGSL** | **Direct native control.** Hardware `android.graphics.RenderEffect` is baseline across 100% of supported devices (`minSdk = 31`), plus `RuntimeShader` AGSL progressive blur/frosted glass (API 33+) via `Haze`, with adaptive scrim fallback for Reduce Transparency / Power Save / Low-RAM. | `BackdropFilter` works well under Impeller, but Android Vulkan driver bugs on budget GPUs (Mali/PowerVR) still require Skia fallback where blur during scroll can drop below 120fps. | **Weak on Android.** No first-class backdrop blur; relies on third-party Skia or fragile native view wrappers that frequently drop frames on 120Hz scroll or fail across OEM Android versions. |
| **`VibrationEffect.Composition` Haptics** | **Zero-overhead direct API.** `VibratorManager` + `VibrationEffect.Composition` (`PRIMITIVE_CLICK/TICK/LOW_TICK/THUD/QUICK_RISE/QUICK_FALL`, per-primitive amplitude scaling) are baseline on `minSdk = 31` (with `areAllPrimitivesSupported` motor capability probing + modern `HapticFeedbackConstants`). | Only exposes basic `HapticFeedback.lightImpact/selectionClick`. Custom tactile grammar requires writing and maintaining native Kotlin `MethodChannel` plugins anyway. | Same limitation; stock haptics are coarse. Rich Android primitive compositions require writing custom native Kotlin TurboModules. |
| **Foreground Services & Android 16 Live Updates** | **First-class.** Direct Kotlin `Service` (`specialUse`), `onTimeout()` (API 35+), zero-polling `setUsesChronometer(true)`, and Android 16 `setRequestPromotedOngoing(true)` Live Updates with **<15 MB** background RSS. | **Painful.** Background Dart isolates consume 40–80 MB RAM and are aggressively killed by OEMs; serious timer apps end up writing the entire timer engine & FGS in native Kotlin anyway, duplicating state across MethodChannels. | **Painful.** Headless JS tasks cannot reliably drive an 8–14h study timer; requires writing the entire `TimerForegroundService` and notification layer in native Kotlin anyway. |
| **Home Screen Widgets (`Jetpack Glance`)** | **Native Compose-style (`Jetpack Glance`).** Shares Kotlin models, Room DAOs, and theme tokens directly with zero duplicate architecture. | `home_widget` still forces you to write native Kotlin `AppWidgetProvider` + XML/Glance layouts manually. | Requires writing native Kotlin `AppWidgetProvider` + XML/Glance manually. |

### 2.2 Recommendation: 100% Native Kotlin + Jetpack Compose

**Decision:** Build **Nibanus's Study Tracker** (`com.nibanus.studytracker`) strictly in **Native Android (Kotlin + Jetpack Compose + Room SQLite + Jetpack Glance)** targeting **Android 12+ (`minSdk = 31`)**.

**Why this is unambiguous:**
1. **Core Android-native pillars must be Kotlin regardless:** `TimerForegroundService`, Android 16 Promoted Live Updates, `VibrationEffect.Composition` tactile primitives, hardware `RenderEffect`/AGSL frosted chrome, and Home Screen Widgets (`Jetpack Glance`) cannot be written cleanly in Dart or TypeScript. Picking Flutter or React Native would force a **dual-codebase hybrid** with IPC serialization bugs, heavier memory footprint, and slower cold start for **zero benefit** (since this is explicitly an Android app).
2. **Cold-start and 120Hz craft:** Native Compose + R8 + Baseline Profiles is the only stack that reliably delivers `<250ms` cold-start latency, native `RenderEffect`/AGSL frosted surfaces, zero-GC custom `Canvas` analytics scrubbing at 120fps, and ~10 MB release APK size.
3. **Zero external runtime debt:** No engine upgrade breakage, no bridge plugins lagging behind Android 15/16 FGS and Live Update APIs.

### 2.3 Target SDK & Core Dependency Families

> **Phase 0 Scaffold Rule (Mandatory):** Do **not** hardcode unverified future artifact numbers before scaffolding. At Phase 0 project initialization, resolve and pin the latest mutually compatible stable versions in `gradle/libs.versions.toml` directly against live **Google Maven (`dl.google.com`)** and **Maven Central**, explicitly validating the **AGP <-> Gradle <-> Kotlin <-> KSP <-> Hilt <-> Compose BOM** compatibility matrix before writing application code.

| Layer | Selection | Target Family / SDK Policy | Rationale |
|---|---|---|---|
| **Android SDK** | `compileSdk` / `targetSdk` / `minSdk` | **`36` / `36` / `31` (LOCKED — Android 12+)** | API 36 (Android 16) unlocks Promoted Live Updates & meets Play Store target-API policy. Locking **`minSdk = 31`** eliminates all API 26–30 legacy compat branches: native `RenderEffect`, `VibratorManager`/`VibrationEffect.Composition`, Material You Dynamic Color, and Android 12+ `SplashScreen` are baseline on 100% of devices (with progressive enhancement for API 33+ AGSL/`POST_NOTIFICATIONS` and API 36+ Live Updates). |
| **Build Toolchain** | AGP + Kotlin + KSP + JDK | Latest stable **AGP 8.x/9.x**, **Kotlin 2.x**, matching **KSP**, **JDK 21 LTS** | Fast incremental KSP compilation (zero KAPT), Compose Strong Skipping enabled by default. |
| **UI & Motion** | Jetpack Compose BOM | Latest stable **Compose BOM** (`ui`, `foundation`, `animation`, `material3`) | `SharedTransitionLayout`, `GraphicsLayer`, `LookaheadScope`, custom `Canvas`, adaptive Material 3 primitives. |
| **Backdrop Blur** | Haze (`dev.chrisbanes.haze`) | Latest stable (`1.x`) | Native `RenderEffect` baseline (API 31+) & AGSL progressive blur (API 33+) with graceful translucent scrim fallback on Reduce Transparency, Power Save, and Low-RAM devices. |
| **Local Database** | Room (SQLite WAL) | Latest stable **`androidx.room` `2.x`** (KSP) | Battle-tested Android SQLite WAL bindings, `@Transaction`, reactive `Flow`, schema export + migration testing, `VACUUM INTO` / WAL checkpoint control. |
| **Preferences** | Jetpack DataStore | Latest stable **`datastore-preferences` `1.x`** | Async, type-safe, corruption-resistant replacement for `SharedPreferences`. |
| **Dependency Injection** | Hilt (`dagger.hilt`) | Latest KSP-compatible stable | Zero-reflection compile-time DI with first-class `ViewModel`, `Service`, `BroadcastReceiver`, and `WorkManager` integration. |
| **Navigation** | Navigation Compose | Latest stable with `@Serializable` type-safe routes | Compile-time route safety + seamless `SharedTransitionLayout` integration. |
| **Widgets** | Jetpack Glance | Latest stable **`androidx.glance:glance-appwidget` `1.x`** | Kotlin/Compose-style declarative AppWidgets sharing `:core:model` and `:core:database`. |
| **Serialization** | `kotlinx.serialization` | Latest Kotlin-2.x-matched stable (`json`) | Fast, reflection-free JSON for `ThemeSpecV1` import/export and open data backup. |
| **Background Tasks** | Jetpack WorkManager | Latest stable **`androidx.work` `2.x`** | Reliable deferred jobs (day-reset widget refresh, rollup rebuilds, optional SAF backup in v1.5). |
| **Performance** | ProfileInstaller + Macrobenchmark | Latest stable **`androidx.profileinstaller`** + **`androidx.benchmark`** | Automated Baseline Profile generation + CI cold-start & 120Hz frame-timing regression checks. |
| **Strict Exclusions (v1.0)** | — | **ZERO** `INTERNET` permission, zero billing/IAP SDKs, zero Retrofit/OkHttp, zero Ad/Analytics/Crash/AI SDKs | 100% free/personal/OSS posture; enforces absolute privacy, smallest possible DEX/APK, and zero network lag. |

---

## 3. App Architecture & Module Layout

### 3.1 Architectural Principles (Pragmatic UDF — No Over-Engineering)

- **Unidirectional Data Flow (UDF):** `Room / TimerEngine -> StateFlow<UiState> (ViewModel) -> Stateless Compose UI -> Intent/Event callbacks`.
- **Single Source of Truth:**
  - Historical & persisted state lives exclusively in **Room SQLite**.
  - Active live timer state lives in **`TimerEngine`** (a singleton in `:core:timer` backed atomically by the `active_timer_state` Room table and observed by both `TimerForegroundService` and UI ViewModels).
- **Anti-Boilerplate Rule:** Do **NOT** create `data`/`domain`/`presentation` sub-modules per feature or 1-line `GetSubjectsUseCase` pass-through wrappers. ViewModels may observe DAOs / thin repositories directly for CRUD; complex business rules (clock math, boundary splitting, analytics aggregation, theme parsing) live as pure, unit-tested Kotlin engines in `:core:*`.

### 3.2 Module Dependency Graph (6 Pragmatic Modules for v1.0)

Keep v1.0 lean with **6 focused Gradle modules** and a **single clean build variant** (no product-flavor split required) — fast incremental compilation, strict dependency direction, and zero multi-module ceremony. UI features and Glance widgets live inside `:app` using clean **package-by-feature** isolation; extracting `:feature:*` or `:widget` into standalone Gradle modules is an optional v1.5+ refactor only if codebase size warrants it.

```mermaid
flowchart TD
    app[":app<br/>(MainActivity, NavHost, FGS, Receivers,<br/>feature/* packages, Glance Widgets)"]
    benchmark[":benchmark<br/>(Macrobenchmark + Baseline Profiles)"]

    coreTimer[":core:timer<br/>(TimerEngine, Clocks, Splitter,<br/>PomodoroPhaseMachine, RebootRecovery)"]
    coreDb[":core:database<br/>(Room DB, DAOs, RollupRebuilder,<br/>Backup/Export, DataStore)"]
    coreDs[":core:designsystem<br/>(Theme Tokens, Springs, Haptics, Haze)"]
    coreModel[":core:model<br/>(Pure JVM Kotlin Models & Math)"]

    app --> coreTimer & coreDb & coreDs & coreModel
    benchmark -.-> app

    coreTimer --> coreDb & coreModel
    coreDb --> coreModel
    coreDs --> coreModel
```

### 3.3 Module Responsibilities & Directory Sketch

```text
d:\MyOwnTimer\                         # Package namespace: com.nibanus.studytracker
├── gradle/libs.versions.toml          # Single version catalog (resolved at Phase 0)
├── app/
│   └── src/main/                      # Application, MainActivity, NavHost, TimerForegroundService,
│       │                              # BootRecoveryReceiver, TimerActionReceiver (single clean variant)
│       ├── feature/
│       │   ├── timer/                 # Today Home, Active Focus Mode, Living Chronometer Capsule
│       │   ├── analytics/             # Custom 120fps Canvas Charts, 24h Timeline, Heatmap, Momentum
│       │   ├── planner/               # Subjects, Sub-Topics, Tags, Todos, D-Day Goals
│       │   └── themes/                # Live Theme Studio, 6 Starter Presets, JSON/MOT1: Import/Export
│       └── widget/                    # Jetpack Glance Widgets:
│                                      #   v1.0: 2x1 Active/Quick-Start Pill, 4x2 Today Command Center
│                                      #   v1.5: 4x2 / 4x3 Contribution Heatmap Widget
├── core/
│   ├── model/                         # Pure JVM Kotlin: Subject, SubTopic, Tag, StudySession, StudyDayKey,
│   │                                  # TimerMode, ThemeSpecV1 (@Serializable), Analytics Models (@Immutable)
│   ├── database/                      # StudyTrackerDatabase, Entities, DAOs, RollupRebuilder,
│   │                                  # SqliteBackupManager (VACUUM INTO), CsvJsonExporter, DataStoreSettings
│   ├── timer/                         # TimerEngine, MonotonicClock, DayBoundarySplitter, PomodoroPhaseMachine,
│   │                                  # RebootRecoveryHandler
│   └── designsystem/                  # ThemeProvider, Typography (tnum/lnum), MotionTokens (springs),
│                                      # HapticEngine (VibrationEffect.Composition), FrostedSurface (Haze <=20dp)
└── benchmark/                         # Cold-start Macrobenchmark, 120Hz Scroll/Scrub Jank, BaselineProfileGenerator
```

> **Note:** `:core:model` uses the pure `java-library` + Kotlin JVM plugin (zero Android framework dependency), allowing sub-second JVM unit tests for day-boundary splitting, DST transitions, Focus Quality math, and D-Day pacing calculations.

---

## 4. Local-First Data Model & SQLite/Room Schema

### 4.1 SQLite Engine & Storage Conventions

- **Journal Mode:** `RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING` (WAL) — allows UI analytics reads to execute concurrently with timer checkpoint writes without locking.
- **Pragmas (via `RoomDatabase.Callback.onOpen`):**
  - `PRAGMA foreign_keys = ON;`
  - `PRAGMA synchronous = NORMAL;` (crash-safe in WAL mode; eliminates double-fsync stalls on checkpoints; backup uses `VACUUM INTO` after `PRAGMA wal_checkpoint(TRUNCATE);`).
  - `PRAGMA temp_store = MEMORY;`
  - `PRAGMA cache_size = -16000;` (16 MB in-memory page cache — keeps 3+ years of rollups resident in RAM).
  - `PRAGMA mmap_size = 67108864;` (64 MB memory-mapped I/O for low-syscall analytical scans).
- **Primary Keys:** **UUIDv7 (`TEXT`)** generated locally (48-bit ms timestamp prefix + random bits). Lexicographically sortable, globally unique for future zero-conflict v2.0 sync, and human-readable in JSON/CSV exports.
- **Time Representation (Anti-Corruption Standard):**
  - Every instant is stored as **UTC epoch milliseconds (`INTEGER`)**.
  - Every session captures **`timezone_id` (`TEXT`, e.g., `"Asia/Ho_Chi_Minh"`)**, **`utc_offset_min` (`INTEGER`)**, and **`day_reset_minutes` (`INTEGER`, default `0` = `00:00` midnight; configurable `0..360` e.g., `240` for `04:00 AM`)** active at recording time.
  - **`study_day_key` (`INTEGER`, format `YYYYMMDD`, e.g., `20261226`)** is stored directly on sessions and rollups. Integer B-tree range queries (`BETWEEN 20260101 AND 20261231`) execute in microseconds and prevent international travel from silently shifting historical study logs to the wrong day.
- **Sync-Ready Tombstones (Zero v1.0 Cost):** Every mutable user table includes `updated_at_ms INTEGER NOT NULL` and `deleted_at_ms INTEGER` (nullable soft delete), making v2.0 sync strictly additive.

### 4.2 Core Room / SQLite DDL (Aligned with `01-product-spec.md` & `04-analytics-themes.md`)

**18 physical Room `@Entity` tables** (`11` core/planning entities + `2` M:N join tables [`session_tags`, `dday_goal_subjects`] + `5` precomputed analytics rollup tables; app-blocking tables are permanently excluded). All composite primary keys use standard Room `@Entity(primaryKeys = [...])` annotations (no `WITHOUT ROWID` migration hacks required; SQLite clustered indexes + covering secondary indexes easily hit `<50ms`).

```sql
-- 1. SUBJECTS
CREATE TABLE subjects (
    id               TEXT    NOT NULL PRIMARY KEY,   -- UUIDv7
    name             TEXT    NOT NULL,
    color_slot_index INTEGER NOT NULL DEFAULT 0 CHECK (color_slot_index BETWEEN 0 AND 11),
    color_hex        TEXT    NOT NULL,               -- custom override or resolved slot hex
    icon_key         TEXT    NOT NULL DEFAULT 'book',
    daily_goal_sec   INTEGER NOT NULL DEFAULT 0,     -- 0 = no per-subject daily target
    weekly_goal_sec  INTEGER NOT NULL DEFAULT 0,     -- 0 = no per-subject weekly target
    sort_order       INTEGER NOT NULL DEFAULT 0,
    is_archived      INTEGER NOT NULL DEFAULT 0,     -- 0/1
    created_at_ms    INTEGER NOT NULL,
    updated_at_ms    INTEGER NOT NULL,
    deleted_at_ms    INTEGER
);
CREATE INDEX idx_subjects_active_order ON subjects (is_archived, sort_order) WHERE deleted_at_ms IS NULL;

-- 2. SUB-TOPICS (strictly 1-level child of a Subject, e.g., Math -> Linear Algebra)
CREATE TABLE sub_topics (
    id              TEXT    NOT NULL PRIMARY KEY,
    subject_id      TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    name            TEXT    NOT NULL,
    sort_order      INTEGER NOT NULL DEFAULT 0,
    is_archived     INTEGER NOT NULL DEFAULT 0,
    created_at_ms   INTEGER NOT NULL,
    updated_at_ms   INTEGER NOT NULL,
    deleted_at_ms   INTEGER
);
CREATE INDEX idx_subtopics_subject ON sub_topics (subject_id, is_archived, sort_order) WHERE deleted_at_ms IS NULL;

-- 3. CROSS-CUTTING TAGS (reusable across subjects, e.g., #MockExam, #Revision, #ProblemSet)
CREATE TABLE tags (
    id              TEXT    NOT NULL PRIMARY KEY,
    name            TEXT    NOT NULL,
    color_hex       TEXT,
    sort_order      INTEGER NOT NULL DEFAULT 0,
    is_archived     INTEGER NOT NULL DEFAULT 0,
    created_at_ms   INTEGER NOT NULL,
    updated_at_ms   INTEGER NOT NULL,
    deleted_at_ms   INTEGER
);
CREATE INDEX idx_tags_active_order ON tags (is_archived, sort_order) WHERE deleted_at_ms IS NULL;

-- 4. TODOS / PLANNER TASKS (declared before study_sessions so sessions can link todo_id)
CREATE TABLE todos (
    id               TEXT    NOT NULL PRIMARY KEY,
    subject_id       TEXT    REFERENCES subjects(id) ON DELETE SET NULL,
    sub_topic_id     TEXT    REFERENCES sub_topics(id) ON DELETE SET NULL,
    title            TEXT    NOT NULL,
    notes            TEXT,
    study_day_key    INTEGER,                       -- YYYYMMDD; NULL = unscheduled inbox/backlog
    recurrence_mask  INTEGER NOT NULL DEFAULT 0,    -- 7-bit ISO weekday mask (bit 0=Mon..bit 6=Sun; 0=one-off)
    is_completed     INTEGER NOT NULL DEFAULT 0,
    completed_at_ms  INTEGER,
    priority         INTEGER NOT NULL DEFAULT 1,    -- 0=low, 1=normal, 2=high
    estimated_min    INTEGER,
    sort_order       INTEGER NOT NULL DEFAULT 0,
    created_at_ms    INTEGER NOT NULL,
    updated_at_ms    INTEGER NOT NULL,
    deleted_at_ms    INTEGER
);
CREATE INDEX idx_todos_day_done ON todos (study_day_key, is_completed, sort_order) WHERE deleted_at_ms IS NULL;

-- 5. STUDY SESSIONS (immutable once finalized; editable with atomic rollup rebuild)
CREATE TABLE study_sessions (
    id                       TEXT    NOT NULL PRIMARY KEY,
    subject_id               TEXT    NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    sub_topic_id             TEXT    REFERENCES sub_topics(id) ON DELETE SET NULL,
    todo_id                  TEXT    REFERENCES todos(id) ON DELETE SET NULL,
    timer_mode               TEXT    NOT NULL,      -- 'STOPWATCH' | 'POMODORO' | 'FLOWMODORO' | 'COUNTDOWN'
    start_utc_ms             INTEGER NOT NULL,
    end_utc_ms               INTEGER NOT NULL,
    active_duration_ms       INTEGER NOT NULL,      -- strictly monotonic net study duration (incl. overtime)
    overtime_ms              INTEGER NOT NULL DEFAULT 0, -- net duration accumulated past Pomodoro/Countdown target
    paused_duration_ms       INTEGER NOT NULL DEFAULT 0,
    pause_count              INTEGER NOT NULL DEFAULT 0,
    longest_uninterrupted_ms INTEGER NOT NULL,      -- max continuous active block inside session
    study_day_key            INTEGER NOT NULL,      -- YYYYMMDD under day_reset_minutes
    timezone_id              TEXT    NOT NULL,      -- IANA TZ e.g. 'Asia/Ho_Chi_Minh'
    utc_offset_min           INTEGER NOT NULL,
    day_reset_minutes        INTEGER NOT NULL,      -- 0..360, default 0 = 00:00 midnight (e.g. 240 = 04:00 AM)
    split_group_id           TEXT,                  -- non-null links segments split across day-reset boundary
    is_manual_entry          INTEGER NOT NULL DEFAULT 0,
    note                     TEXT,
    created_at_ms            INTEGER NOT NULL,
    updated_at_ms            INTEGER NOT NULL,
    deleted_at_ms            INTEGER,
    CHECK (end_utc_ms >= start_utc_ms),
    CHECK (active_duration_ms >= 0),
    CHECK (overtime_ms >= 0)
);
CREATE INDEX idx_sessions_day_start    ON study_sessions (study_day_key, start_utc_ms) WHERE deleted_at_ms IS NULL;
CREATE INDEX idx_sessions_subject_day  ON study_sessions (subject_id, study_day_key) WHERE deleted_at_ms IS NULL;
CREATE INDEX idx_sessions_split_group  ON study_sessions (split_group_id) WHERE split_group_id IS NOT NULL;
CREATE INDEX idx_sessions_utc_range    ON study_sessions (start_utc_ms, end_utc_ms) WHERE deleted_at_ms IS NULL;

-- 6. SESSION <-> TAGS MANY-TO-MANY JOIN
CREATE TABLE session_tags (
    session_id TEXT NOT NULL REFERENCES study_sessions(id) ON DELETE CASCADE,
    tag_id     TEXT NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    PRIMARY KEY (session_id, tag_id)
);
CREATE INDEX idx_session_tags_tag ON session_tags (tag_id, session_id);

-- 7. SESSION PAUSE INTERVALS (enables exact 24h timeline cutouts & fragmentation metrics)
CREATE TABLE session_pauses (
    id                 TEXT    NOT NULL PRIMARY KEY,
    session_id         TEXT    NOT NULL REFERENCES study_sessions(id) ON DELETE CASCADE,
    pause_start_utc_ms INTEGER NOT NULL,
    pause_end_utc_ms   INTEGER NOT NULL,
    duration_ms        INTEGER NOT NULL,
    reason             TEXT    NOT NULL DEFAULT 'USER_MANUAL', -- 'USER_MANUAL'|'PHONE_CALL'|'REBOOT_GAP'|'AUTO_IDLE'
    CHECK (pause_end_utc_ms >= pause_start_utc_ms)
);
CREATE INDEX idx_pauses_session ON session_pauses (session_id, pause_start_utc_ms);

-- 8. ACTIVE TIMER CHECKPOINT (Singleton row id = 1; survives process death & reboot)
CREATE TABLE active_timer_state (
    id                          INTEGER NOT NULL PRIMARY KEY CHECK (id = 1),
    session_id                  TEXT    NOT NULL,
    split_group_id              TEXT,
    subject_id                  TEXT    NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    sub_topic_id                TEXT    REFERENCES sub_topics(id) ON DELETE SET NULL,
    todo_id                     TEXT    REFERENCES todos(id) ON DELETE SET NULL,
    tag_ids_json                TEXT    NOT NULL DEFAULT '[]',  -- JSON array of UUIDv7 tag IDs persisted on stop
    timer_mode                  TEXT    NOT NULL,
    status                      TEXT    NOT NULL,   -- 'IDLE' | 'RUNNING' | 'PAUSED' | 'BREAK_RUNNING'
    is_overtime                 INTEGER NOT NULL DEFAULT 0,     -- 1 when Pomodoro/Countdown crossed target
    session_start_utc_ms        INTEGER NOT NULL,
    segment_start_utc_ms        INTEGER NOT NULL,   -- wall anchor for current running/paused segment
    segment_start_elapsed_ms    INTEGER NOT NULL,   -- SystemClock.elapsedRealtime() at segment start
    accumulated_active_ms       INTEGER NOT NULL DEFAULT 0,
    accumulated_paused_ms       INTEGER NOT NULL DEFAULT 0,
    pause_count                 INTEGER NOT NULL DEFAULT 0,
    current_block_ms            INTEGER NOT NULL DEFAULT 0,
    longest_block_ms            INTEGER NOT NULL DEFAULT 0,
    target_duration_ms          INTEGER,            -- non-null for POMODORO / COUNTDOWN / BREAK
    pomodoro_cycle_index        INTEGER NOT NULL DEFAULT 0,
    boot_count                  INTEGER NOT NULL,   -- Settings.Global.BOOT_COUNT
    last_checkpoint_utc_ms      INTEGER NOT NULL,
    last_checkpoint_elapsed_ms  INTEGER NOT NULL,
    shutdown_detected_utc_ms    INTEGER,            -- populated by ACTION_SHUTDOWN receiver
    timezone_id                 TEXT    NOT NULL,
    day_reset_minutes           INTEGER NOT NULL
);

-- 9. ACTIVE PAUSES BUFFER (holds pause intervals for the currently running session until finalized)
CREATE TABLE active_session_pauses (
    id                 TEXT    NOT NULL PRIMARY KEY,
    session_id         TEXT    NOT NULL,
    pause_start_utc_ms INTEGER NOT NULL,
    pause_end_utc_ms   INTEGER,                     -- NULL while currently paused
    reason             TEXT    NOT NULL DEFAULT 'USER_MANUAL'
);

-- 10. D-DAY EXAM / MILESTONE GOALS
CREATE TABLE dday_goals (
    id                         TEXT    NOT NULL PRIMARY KEY,
    title                      TEXT    NOT NULL,
    start_date_key             INTEGER NOT NULL,              -- YYYYMMDD pacing baseline start
    target_date_key            INTEGER NOT NULL,              -- YYYYMMDD exam/milestone date
    target_total_sec           INTEGER,                       -- optional hours target for mathematical pacing forecast
    planned_rest_weekdays_mask INTEGER NOT NULL DEFAULT 0,    -- 7-bit ISO weekday mask excluded from study-day count
    pace_window_days           INTEGER NOT NULL DEFAULT 14,   -- 7 | 14 | 30 rolling baseline
    color_hex                  TEXT    NOT NULL,
    is_pinned                  INTEGER NOT NULL DEFAULT 0,    -- shown on Today header / widget
    sort_order                 INTEGER NOT NULL DEFAULT 0,
    created_at_ms              INTEGER NOT NULL,
    updated_at_ms              INTEGER NOT NULL,
    deleted_at_ms              INTEGER
);
CREATE INDEX idx_dday_pinned_date ON dday_goals (is_pinned DESC, target_date_key ASC) WHERE deleted_at_ms IS NULL;

-- 11. D-DAY GOAL <-> SUBJECTS MANY-TO-MANY JOIN
CREATE TABLE dday_goal_subjects (
    goal_id    TEXT NOT NULL REFERENCES dday_goals(id) ON DELETE CASCADE,
    subject_id TEXT NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    PRIMARY KEY (goal_id, subject_id)
);
-- Note: Zero rows in dday_goal_subjects for a goal_id means the goal tracks total study across ALL subjects.

-- 12. PLANNED REST DAYS (excluded from Consistency Rate CR_30 & streak penalties)
CREATE TABLE rest_days (
    study_day_key INTEGER NOT NULL PRIMARY KEY,     -- YYYYMMDD
    note          TEXT,
    created_at_ms INTEGER NOT NULL
);

-- 13. CUSTOM THEMES (JSON-tokenized ThemeSpecV1; shareable via .mottheme.json / MOT1: code / QR v1.5)
CREATE TABLE themes (
    id                 TEXT    NOT NULL PRIMARY KEY,
    name               TEXT    NOT NULL,
    is_builtin         INTEGER NOT NULL DEFAULT 0,
    is_active          INTEGER NOT NULL DEFAULT 0,
    schema_version     INTEGER NOT NULL DEFAULT 1,
    config_json        TEXT    NOT NULL,            -- serialized ThemeSpecV1 JSON
    wallpaper_path     TEXT,                        -- app-internal copied image path (v1.5)
    wallpaper_hash     TEXT,                        -- SHA-256 content hash for deduplication & cache invalidation
    preview_accent_hex TEXT    NOT NULL,
    created_at_ms      INTEGER NOT NULL,
    updated_at_ms      INTEGER NOT NULL,
    deleted_at_ms      INTEGER
);

-- 14. MATERIALIZED UNINTERRUPTED ACTIVE SEGMENTS (powers Q4 24h Timeline <1ms & Q5 exact Median/P90 <8ms)
-- Deterministically derived from study_sessions minus session_pauses (> pause_grace_ms), split at day_reset_minutes.
CREATE TABLE active_segments (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id          TEXT    NOT NULL REFERENCES study_sessions(id) ON DELETE CASCADE,
    subject_id          TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    study_day_key       INTEGER NOT NULL,           -- YYYYMMDD
    start_utc_ms        INTEGER NOT NULL,
    end_utc_ms          INTEGER NOT NULL,
    duration_ms         INTEGER NOT NULL CHECK (duration_ms > 0),
    start_minute_of_day INTEGER NOT NULL CHECK (start_minute_of_day BETWEEN 0 AND 1439),
    end_minute_of_day   INTEGER NOT NULL CHECK (end_minute_of_day BETWEEN 1 AND 1440),
    is_deep_25          INTEGER NOT NULL,           -- 1 if effective uninterrupted span (incl. split_group continuity) >= 25m
    is_deep_45          INTEGER NOT NULL            -- 1 if effective uninterrupted span (incl. split_group continuity) >= 45m
);
CREATE INDEX idx_segments_day_timeline ON active_segments (study_day_key, start_minute_of_day, subject_id);
CREATE INDEX idx_segments_day_duration ON active_segments (study_day_key, duration_ms);
CREATE INDEX idx_segments_session      ON active_segments (session_id);

-- 15. PRECOMPUTED DAILY SUBJECT ROLLUPS (powers Q1 Heatmap, Q3 Breakdown/Focus Quality, Momentum, D-Day)
CREATE TABLE daily_subject_rollups (
    study_day_key            INTEGER NOT NULL,      -- YYYYMMDD
    subject_id               TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    total_active_ms          INTEGER NOT NULL,
    total_paused_ms          INTEGER NOT NULL,
    session_count            INTEGER NOT NULL,
    pause_count              INTEGER NOT NULL,      -- only pauses > pause_grace_ms
    segment_count            INTEGER NOT NULL,      -- count of uninterrupted active_segments
    longest_uninterrupted_ms INTEGER NOT NULL,
    deep_work_ms_25m         INTEGER NOT NULL,      -- sum of uninterrupted spans >= 25m
    deep_work_ms_45m         INTEGER NOT NULL,      -- sum of uninterrupted spans >= 45m
    micro_under_10_ms        INTEGER NOT NULL,      -- sum of fragmented spans < 10m
    first_start_utc_ms       INTEGER NOT NULL,
    last_end_utc_ms          INTEGER NOT NULL,
    updated_at_ms            INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, subject_id)
);
CREATE INDEX idx_rollup_subject_day ON daily_subject_rollups (subject_id, study_day_key);

-- 16. PRECOMPUTED HOURLY ROLLUPS (powers Q2 Subject-Filterable 24x7 Circadian Matrix in <6ms)
CREATE TABLE hourly_activity_rollups (
    study_day_key    INTEGER NOT NULL,              -- YYYYMMDD
    hour_of_day      INTEGER NOT NULL CHECK (hour_of_day BETWEEN 0 AND 23),
    iso_weekday      INTEGER NOT NULL CHECK (iso_weekday BETWEEN 1 AND 7), -- 1=Mon..7=Sun
    subject_id       TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    total_active_ms  INTEGER NOT NULL,
    deep_work_ms_25m INTEGER NOT NULL,
    session_count    INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, hour_of_day, subject_id)
);
CREATE INDEX idx_hourly_weekday_hour
    ON hourly_activity_rollups (study_day_key, iso_weekday, hour_of_day, total_active_ms, deep_work_ms_25m);

-- 17. PRE-BUCKETED DAILY DURATION HISTOGRAM (powers Q6 multi-year histogram in <2ms)
-- bucket_idx: 0=<10m, 1=10-20m, 2=20-30m, 3=30-45m, 4=45-60m, 5=60-90m, 6=90m+
CREATE TABLE daily_duration_buckets (
    study_day_key INTEGER NOT NULL,                 -- YYYYMMDD
    subject_id    TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    bucket_idx    INTEGER NOT NULL CHECK (bucket_idx BETWEEN 0 AND 6),
    block_count   INTEGER NOT NULL,
    total_ms      INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, subject_id, bucket_idx)
);

-- 18. ROLLUP CONSISTENCY & SELF-HEALING WATERMARK
CREATE TABLE rollup_metadata (
    singleton_id        INTEGER PRIMARY KEY CHECK (singleton_id = 1),
    rollup_version      INTEGER NOT NULL,
    day_reset_minutes   INTEGER NOT NULL,
    pause_grace_ms      INTEGER NOT NULL DEFAULT 15000, -- pauses <= 15s do not fracture uninterrupted blocks
    last_rebuilt_utc_ms INTEGER NOT NULL
);
```

### 4.3 Settings Boundary (DataStore vs. Room)

Lightweight scalar preferences live in **Jetpack DataStore Preferences** (`user_prefs.preferences_pb`), pre-warmed asynchronously into an in-memory `StateFlow`:
- `day_reset_minutes: Int = 0` (**LOCKED default: `00:00` midnight**; configurable `0..360` in 30-min steps, i.e., `00:00` to `06:00` for late-night studiers).
- `min_session_discard_sec: Int = 15` (sessions shorter than threshold prompt/discard cleanly).
- `pause_grace_ms: Long = 15_000L` (brief pauses <= 15s merge uninterrupted focus segments in `active_segments`).
- `daily_total_goal_sec: Int = 14400` (default 4h).
- `default_timer_mode: TimerMode`, Pomodoro lengths (`focusMin`, `shortBreakMin`, `longBreakMin`, `cyclesBeforeLongBreak`, `allowOvertime = true`), Flowmodoro ratio (`breakDivisor = 5`, v1.5).
- `active_theme_id: String`, `oled_dim_enabled: Boolean = true`, `oled_dim_timeout_sec: Int = 60`, `oled_dim_luminance: Float = 0.28f`.
- `haptics_enabled: Boolean = true`, `haptics_intensity: Float = 1.0f`.

### 4.4 Idempotent Rollup Maintenance & Day-Reset Recalculation

- **Zero-Drift Rollup Strategy:** Never increment/decrement rollup counters blindly (floating errors accumulate on edits/deletes). Instead, whenever a session is finalized, edited, split, or soft-deleted, execute a single Room `@Transaction`:
  1. Write/update `study_sessions`, `session_tags`, and `session_pauses`.
  2. Delete & deterministically recompute **`active_segments`**, **`daily_subject_rollups`**, **`hourly_activity_rollups`**, and **`daily_duration_buckets`** **only for the affected `study_day_key`(s)** (1–2 days max).
  3. **Cross-Boundary Continuity Preservation:** When rebuilding `active_segments` and rollups for a day containing a `split_group_id`, `RollupRebuilder` joins sibling segments sharing `split_group_id` to evaluate true uninterrupted span duration before setting `is_deep_25`, `is_deep_45`, and `longest_uninterrupted_ms` — so late-night studiers crossing `00:00` midnight (or a custom `04:00 AM` reset boundary) are never penalized with false fragmentation!
  4. Because a single day contains `<30` sessions, full single-day recomputation takes `<1.5ms` and is 100% mathematically idempotent.
- **Changing `day_reset_minutes` Setting:** Prompt the user explicitly:
  - *Option 1 (Default — Apply going forward):* Zero mutation of past days; `study_day_key` recorded on historical sessions stays intact.
  - *Option 2 (Re-bucket past history):* Runs a one-shot `WorkManager` / background transaction iterating all non-deleted `study_sessions`, re-splitting/re-bucketing `active_segments` against the new `day_reset_minutes`, rebuilding all rollup tables, and updating `rollup_metadata` (~250–380ms for 11,000 sessions / 3 years).
- **Scale Reality Check:** 3 years × ~10 sessions/day = `~11,000` rows in `study_sessions`, `~25,000` rows in `active_segments`, `~4,400` rows in `daily_subject_rollups`, `~6,500` rows in `hourly_activity_rollups`, `~6,000` rows in `daily_duration_buckets` (~7 MB raw + <1 MB rollups, all resident in the 16 MB SQLite page cache). Parallel `Q1..Q6` analytics queries complete in **12–18ms** (end-to-end hub open `<50ms`).

---

## 5. Bulletproof Timer Engine

### 5.1 Core Invariant: Monotonic Elapsed Math, Never Tick Counters

A `1-second` coroutine ticker is **strictly a display refresh trigger** — never a time accumulator.

- **Elapsed Clock:** `SystemClock.elapsedRealtime()` (milliseconds since boot, includes CPU deep sleep / Doze, strictly monotonic, immune to NTP clock sync, manual clock changes, timezone hops, and DST jumps).
- **Wall-Clock Anchor:** `System.currentTimeMillis()` + `ZoneId.systemDefault()`, used exclusively for timeline placement (`start_utc_ms`, `end_utc_ms`), human-readable history, and detecting day-reset crossings.

```kotlin
// Pure function — deterministic and unit-testable via injected MonotonicClock
fun computeLiveActiveMs(state: ActiveTimerState, nowElapsedMs: Long): Long = when (state.status) {
    TimerStatus.RUNNING -> {
        val delta = (nowElapsedMs - state.segmentStartElapsedMs).coerceAtLeast(0L)
        state.accumulatedActiveMs + delta
    }
    TimerStatus.PAUSED, TimerStatus.BREAK_RUNNING -> state.accumulatedActiveMs
    TimerStatus.IDLE -> 0L
}
```

### 5.2 State Machine & Atomic Persistence

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> RUNNING : start(subjectId, mode)
    RUNNING --> PAUSED : pause(reason)
    PAUSED --> RUNNING : resume()
    RUNNING --> RUNNING : switchSubject() [atomic stop + start]
    RUNNING --> RUNNING : crossDayReset() [atomic boundary split]
    RUNNING --> BREAK_RUNNING : pomodoroFocusComplete()
    BREAK_RUNNING --> RUNNING : startNextFocusCycle()
    RUNNING --> IDLE : stop() [finalize + rollup tx]
    PAUSED --> IDLE : stop() [finalize + rollup tx]
    BREAK_RUNNING --> IDLE : stop()
```

- **Checkpoint Policy:** Every state transition writes atomically to `active_timer_state` inside a Room transaction (`<1ms`). While `RUNNING`, `TimerForegroundService` also writes a lightweight checkpoint every **60 seconds** (updating `last_checkpoint_utc_ms`, `last_checkpoint_elapsed_ms`, `current_block_ms`) so even an abrupt battery-pull crash has <=60s uncertainty.
- **Subject Switching:** Single atomic transaction — closes Session A at `nowElapsedMs` / `nowUtcMs`, updates rollups for A, and starts Session B at the exact same timestamp (`0ms` gap, instant tactile feedback).

### 5.3 Process Death & Device Reboot Recovery

Every checkpoint stores `bootCount = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)` (baseline on `minSdk = 31`).

| Failure Scenario | Detection Signal | Exact Recovery Behavior |
|---|---|---|
| **Process killed by OEM / Low Memory (NO reboot)** | `currentBootCount == saved.bootCount` AND `nowElapsedMs >= saved.segmentStartElapsedMs` | **100% lossless silent recovery.** On service restart (`START_STICKY`) or app launch, `TimerEngine` restores `active_timer_state` and computes exact elapsed ms from `elapsedRealtime()`. Zero lost seconds. |
| **Graceful Device Shutdown + Reboot** | `currentBootCount != saved.bootCount` AND `shutdown_detected_utc_ms != null` (captured by `ACTION_SHUTDOWN` receiver) | `BootRecoveryReceiver` (`ACTION_BOOT_COMPLETED`) calculates exact active time up to `shutdown_detected_utc_ms`, updates Room to pause cleanly at shutdown time (recording a `REBOOT_GAP` pause), and posts a **standard recovery notification** (*"Paused when phone powered off — tap to resume"*). **Android 15/16 Rule:** `BootRecoveryReceiver` **MUST NEVER** call `startForegroundService()` from `BOOT_COMPLETED` (throws `ForegroundServiceStartNotAllowedException`); FGS starts only when the user taps Resume or opens the app. |
| **Sudden Crash / Dead Battery + Reboot** | `currentBootCount != saved.bootCount` AND `shutdown_detected_utc_ms == null` (or `nowElapsedMs < saved.segmentStartElapsedMs`) | `BootRecoveryReceiver` (or next app launch) updates Room only — reconstructing safe active duration up to `last_checkpoint_utc_ms` (<=60s max loss), pausing cleanly without launching any background FGS, and prompting the user to resume/adjust/discard on next open. Never produces negative durations or phantom 12-hour ghost sessions. |

### 5.4 Timezone & DST Handling

- **During an active session:** Duration is derived strictly from `elapsedRealtime()`. A 2:00 AM -> 3:00 AM spring-forward or 2:00 AM -> 1:00 AM fall-back DST transition **never** adds or subtracts 3,600,000ms from `active_duration_ms`.
- **Wall-clock alignment:** `ACTION_TIMEZONE_CHANGED` and `ACTION_TIME_CHANGED` broadcast receivers trigger `TimerEngine.recomputeNextDayResetAlarm()` so the next custom day-reset boundary alarm stays accurate if the user travels across timezones mid-session.
- **Timeline display on DST days:** 24-hour timeline renders using UTC instants mapped via `ZonedDateTime` for the session's `timezone_id` (cleanly handling 23h and 25h local calendar days without overlap crashes).

### 5.5 Day-Reset Boundary Splitting (Default `00:00` Midnight; Configurable `00:00–06:00`)

```kotlin
fun studyDayKey(instantUtcMs: Long, zoneId: ZoneId, dayResetMinutes: Int): Int {
    val shifted = Instant.ofEpochMilli(instantUtcMs)
        .atZone(zoneId)
        .minusMinutes(dayResetMinutes.toLong())
    return shifted.year * 10_000 + shifted.monthValue * 100 + shifted.dayOfMonth
}

fun nextDayResetUtcMs(nowUtcMs: Long, zoneId: ZoneId, dayResetMinutes: Int): Long {
    val nowZoned = Instant.ofEpochMilli(nowUtcMs).atZone(zoneId)
    val resetTime = LocalTime.of(dayResetMinutes / 60, dayResetMinutes % 60)
    var candidate = nowZoned.toLocalDate().atTime(resetTime).atZone(zoneId)
    if (!candidate.toInstant().toEpochMilli().let { it > nowUtcMs }) {
        candidate = nowZoned.toLocalDate().plusDays(1).atTime(resetTime).atZone(zoneId)
    }
    return candidate.toInstant().toEpochMilli()
}
```

**Splitting Protocol:**
1. Whenever a session starts or resumes, `TimerEngine` computes `nextResetUtcMs` and schedules an exact boundary trigger (`AlarmManager` + in-service coroutine delay).
2. When `nowUtcMs >= nextResetUtcMs` (either live at the active reset boundary — default `00:00:00.000` midnight or custom e.g. `04:00:00.000 AM` — OR retroactively on stop/recovery if multiple boundaries were crossed):
   - Assign a shared `splitGroupId` UUID (reusing existing `splitGroupId` if already split).
   - Commit **Segment 1** `[startUtcMs, nextResetUtcMs)` to `study_sessions` with `study_day_key = day N`, clipping any pauses that spanned `nextResetUtcMs` cleanly at the boundary.
   - Re-anchor `active_timer_state` to **Segment 2** starting at `nextResetUtcMs` with `study_day_key = day N + 1`.
   - Invoke `RollupRebuilder` for `day N`: deterministically decomposes `study_sessions` minus `session_pauses` (`> pause_grace_ms`) into `active_segments` clipped to `[0..1440)` day-reset minutes, while preserving uninterrupted-block continuity across `split_group_id` so `longest_uninterrupted_ms`, `deep_work_ms_25m`, and `deep_work_ms_45m` remain accurate. Refresh the live notification (`when` anchor) and push updates to Glance widgets.

### 5.6 Surviving OEM Battery Killers & Android 15/16 FGS Rules

#### Foreground Service Declaration (`AndroidManifest.xml`)
- **NEVER use `dataSync`:** Android 15/16 enforces a strict **6-hour / 24h timeout** on `dataSync` FGS (`RemoteServiceException` crash if exceeded). Serious YPT students routinely study 8–14 hours/day.
- **NEVER use `shortService`:** 3-minute hard cap.
- **USE `specialUse`:**
  ```xml
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
  <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
  <uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS" />
  <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
  <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
  <uses-permission android:name="android.permission.VIBRATE" />

  <service
      android:name=".service.TimerForegroundService"
      android:exported="false"
      android:foregroundServiceType="specialUse">
      <property
          android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
          android:value="User-initiated real-time study chronometer, Pomodoro/Countdown phase alerts, and custom day-reset boundary tracking." />
  </service>
  ```
- **Android 15/16 FGS Compliance & Defensive `onTimeout()`:**
  - **Play Console Declaration:** Submitting a `specialUse` FGS requires completing the Play Console *Foreground Service Permissions* declaration with a brief screen-recorded walkthrough demonstrating user-initiated live chronometer tracking and Pomodoro/Countdown phase alerts.
  - **Defensive `onTimeout(startId: Int, fgsType: Int)`:** Override `onTimeout()` in `TimerForegroundService` to immediately flush a Room WAL checkpoint, ensure the ongoing chronometer notification/exact alarm fallback is armed, and call `stopSelf(startId)` — eliminating any risk of `RemoteServiceException` crashes on Android 15/16.
  - **Strict Foreground-Only Start Rule:** Never invoke `startForegroundService()` from `BOOT_COMPLETED` or background `WorkManager` workers (Android 12–16 `ForegroundServiceStartNotAllowedException`). `TimerForegroundService` launches exclusively from direct user interaction (Activity tap, Glance widget tap, or Notification action).
- **Exact Alarms Policy Note:** Use `SCHEDULE_EXACT_ALARM` (auto-granted on API 31–32, user-grantable on API 33+; always check `alarmManager.canScheduleExactAlarms()` on API 31+ with graceful `setAndAllowWhileIdle` fallback) rather than `USE_EXACT_ALARM` (Play Store restricts `USE_EXACT_ALARM` strictly to dedicated alarm-clock/calendar apps and rejects general study timers).
- **Zero-Polling Ongoing Notification + Android 16 Live Updates (API 36+):**
  - Uses `NotificationCompat.Builder.setUsesChronometer(true)` (plus `setChronometerCountDown(true)` for Pomodoro/Countdown) anchored via `setWhen(System.currentTimeMillis() - liveActiveMs)`. **SystemUI ticks the clock natively with 0% CPU wakeups.** We only call `NotificationManager.notify()` on discrete state transitions (Start, Pause, Resume, Subject Switch, Phase Change).
  - On **Android 16 (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA` / API 36)**: call `setRequestPromotedOngoing(true)`, `setOngoing(true)`, `setColor(subjectColor)` (accent tint allowed), use standard chronometer / `Notification.ProgressStyle`, and **strictly forbid** `setCustomContentView` (`RemoteViews`) and `setColorized(true)` so the timer promotes natively into Android 16's **Live Updates status-bar pill chip and pinned lock-screen card**!
  - Notification action buttons (`Pause/Resume`, `Stop`) route through `PendingIntent.getBroadcast` -> `TimerActionReceiver` so users control sessions directly from the shade/lock screen without opening the Activity.
- **OEM Battery Resilience (Xiaomi HyperOS/MIUI, Samsung One UI, Oppo/OnePlus ColorOS, Vivo, Huawei):**
  1. `TimerForegroundService.onStartCommand` returns `START_STICKY`; `onTaskRemoved()` immediately flushes a WAL checkpoint and keeps the FGS running when `status == RUNNING`.
  2. Never nag on first launch. Expose a clean **Reliability Check** screen in Settings (or a single subtle banner *only if* we detect an unexpected OEM process termination mid-session) that inspects `PowerManager.isIgnoringBatteryOptimizations(packageName)` and deep-links to `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` + concise OEM-specific instructions (e.g., Xiaomi *Autostart* + *No restrictions*, Samsung *Unrestricted battery*).
  3. **Ultimate Backstop:** Even if an OEM kills the service anyway, `active_timer_state` + `SystemClock.elapsedRealtime()` guarantees **zero lost time** when the user returns.

---

## 6. Zero Invasive Permissions Policy

**Nibanus's Study Tracker** (`com.nibanus.studytracker`) is intentionally a **100% free, offline-first study timer, deterministic analytics, and theme craft instrument** — app blocking / babysitting overlays are **explicitly cut (permanent non-goal)**. Eliminating app blocking yields a **single clean Gradle build variant** (identical APK/AAB for GitHub Releases and Google Play), zero special-access permission friction on onboarding, and zero Play Console Accessibility/Overlay rejection risk.

### 6.1 Complete v1.0 Manifest Permission Surface (Minimal & Auditable)

| Permission | API Scope (`minSdk = 31`) | Grant Type | Exact Engineering Purpose |
|---|---|---|---|
| `FOREGROUND_SERVICE` | API 31+ (baseline) | Install-time | Runs `TimerForegroundService` while a study timer is active. |
| `FOREGROUND_SERVICE_SPECIAL_USE` | API 34+ | Install-time | Declares `specialUse` FGS subtype for user-initiated live chronometer & Pomodoro alerts. |
| `POST_NOTIFICATIONS` | API 33+ | Runtime (opt-in) | Displays ongoing live chronometer notification, Pomodoro alerts, and reboot recovery notice. App remains fully usable even if denied. |
| `POST_PROMOTED_NOTIFICATIONS` | API 36+ | Non-runtime | Enables Android 16 Promoted Live Update pill chip and pinned lock-screen chronometer. |
| `RECEIVE_BOOT_COMPLETED` | API 31+ (baseline) | Install-time | Lets `BootRecoveryReceiver` reconcile `active_timer_state` in Room and post a recovery notice after a reboot (never launches an FGS). |
| `VIBRATE` | API 31+ (baseline) | Install-time | Powers frame-synced `VibrationEffect.Composition` tactile feedback (`HapticEngine`, probing `areAllPrimitivesSupported`). |
| `SCHEDULE_EXACT_ALARM` | API 31+ | Auto on 31–32; user-grantable on 33+ | Fires exact Pomodoro/Countdown completion and day-reset triggers (default `00:00` midnight or custom `00:30–06:00`) even in Doze; degrades gracefully to `setAndAllowWhileIdle` if revoked. |

### 6.2 Permanently Excluded / Prohibited Permissions (CI Manifest Guard)

The following permissions and system hooks are **explicitly cut and forbidden** in the merged v1.0 `AndroidManifest.xml` (verified by an automated unit/build manifest check):
- **Zero App-Blocking / Surveillance Hooks:** No `AccessibilityService`, no `PACKAGE_USAGE_STATS` (`UsageStatsManager`), no `SYSTEM_ALERT_WINDOW` overlays, no `QUERY_ALL_PACKAGES`, and no `<queries>` installed-app scanning.
- **Zero Network Access (v1.0):** No `INTERNET` or `ACCESS_NETWORK_STATE` (proving offline-first privacy by OS-level enforcement).
- **Zero Restricted System Alarms / Personal Data:** No `USE_EXACT_ALARM`, no location, contacts, microphone, camera (QR scanning in v1.5 uses opt-in camera only if enabled), or broad external storage permissions (exports/backups use standard Android Storage Access Framework `ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT` with zero storage permissions).

---

## 7. Zero-Lag Performance Plan

### 7.1 Concrete Latency & Frame Budgets

| Metric | Target Budget | Measurement Method |
|---|---|---|
| **Cold Start (TTID)** | **`< 300ms`** mid-range (`< 200ms` flagship) | `:benchmark` `StartupTimingMetric` (`CompilationMode.Partial(BaselineProfileMode.Require)`) |
| **Warm / Hot Start** | **`< 100ms`** | Macrobenchmark + Perfetto |
| **120Hz Frame Time (P95 / P99)** | **`<= 8.33ms`** (UI thread `< 4.0ms`) | `FrameTimingMetric` during subject list fling, sheet drag, and chart scrub |
| **Tap-to-Timer-Start Latency** | **`< 16ms`** (1 frame visual + haptic confirmation) | Optimistic in-memory state transition before async WAL commit |
| **Analytics Hub Open (3 yrs data)** | **`< 50ms`** total query + first canvas frame | Room query profiler + `FrameTimingMetric` seeded with 10,000 synthetic sessions |
| **Release APK Size (v1.0)** | **`< 12 MB`** (arm64-v8a split) | Gradle APK Analyzer (R8 Full Mode + resource shrinking) |

### 7.2 Cold-Start Optimization (`<300ms`)

1. **Zero Main-Thread I/O at Launch:**
   - `Application.onCreate()` performs **zero** Room DB queries, zero disk reads, zero synchronous `WorkManager` init, and zero heavy DI graph instantiation.
   - Use `androidx.core.splashscreen` for instantaneous OS-drawn launch window; render the `Today` shell on Frame 1 while `ActiveTimerState` + today's `daily_subject_rollups` stream in asynchronously (`<8ms` from WAL).
   - Defer non-critical initialization (widget sync, theme cache warmup, old temp cleanup) until after `Activity.reportFullyDrawn()`.
2. **Baseline Profiles + Startup Profiles (`:benchmark`):**
   - Generate and bundle a **Baseline Profile** (`src/main/baseline-prof.txt`) covering:
     - Cold start -> `Today` screen composition -> Room DB open
     - Tap subject -> Start timer -> Pill morph -> Full-screen Focus Mode transition
     - Open Analytics Hub -> Scroll 24h timeline -> Scrub chart
     - Open Theme Studio -> Switch theme
   - Enables ART AOT compilation of Compose + Room hot paths at install time (eliminates 30–50% of cold-start and first-animation JIT jank).
3. **R8 Full Mode & Resource Shrinking:**
   - `isMinifyEnabled = true`, `isShrinkResources = true`, `android.enableR8.fullMode=true`, stripping unused locales/densities via Android App Bundle (`AAB`).

### 7.3 120Hz Compose Rendering & Stability Discipline

1. **Zero-Recomposition Active Timer Ticks:**
   - Never hold `elapsedSeconds` in top-level `HomeScreen` state!
   - Pass a stable `() -> Long` state lambda (or `StateFlow<Long>` collected ONLY inside a tiny leaf composable `TimerDigitsText` or inside `Canvas { draw... }` / `Modifier.drawWithCache`).
   - Result: While the timer ticks every second (or a chronometer ring animates smoothly at 120fps), **0 parent composables recompose** — only the leaf digit node or GPU draw phase updates.
2. **Compose Compiler Stability Gate:**
   - Kotlin 2.x Strong Skipping enabled; every UI state model in `:core:model` annotated `@Immutable` using `kotlinx.collections.immutable.ImmutableList` for lists.
   - CI checks Compose Compiler metrics reports to verify `0` unstable parameters on hot screens (`TodayScreen`, `FocusModeScreen`, `AnalyticsScreen`).
3. **GPU Blur & `RenderEffect` Budget (Aligned with `03` & `04`):**
   - Enforce a hard **`<= 20.dp` blur radius ceiling** applied **strictly to the 3 bounded floating chrome surfaces**: (1) Floating Navigation Bar / Rail Dock, (2) Living Chronometer Capsule (persistent active-timer pill), and (3) Floating Chart Inspection Tooltip.
   - **Never** apply backdrop blur to modal bottom sheets, full-screen surfaces, or `LazyColumn` scrolling item cards (those use solid/translucent elevated surface tokens + `0.5dp` hairline borders).
   - Progressive capability tiering (`minSdk = 31` guarantees hardware `RenderEffect` baseline — zero API 26–30 compat branches):
     - `API 33+`: Bounded AGSL progressive blur (`<= 20.dp`) + frosted tint.
     - `API 31–32`: Bounded uniform `RenderEffect.createBlurEffect` (`<= 20.dp`).
     - **Adaptive Fallback (`PowerManager.isPowerSaveMode == true`, Low-RAM device, or Reduce Transparency enabled):** Crisp elevated translucent/solid scrim + `0.5dp` hairline border (`0ms` blur GPU cost).
4. **120Hz Custom `Canvas` Analytics Charts:**
   - Build all charts (24h timeline, circadian heatmap, contribution grid, bar/line momentum charts) directly with Compose `Canvas` + `drawWithCache` — **zero WebViews, zero legacy `MPAndroidChart` View interop**.
   - Precompute bar/path coordinates into primitive `FloatArray`s via `remember(data, viewportSize)`.
   - Touch-scrubbing writes to a single `mutableFloatStateOf(touchX)` read only inside the draw lambda (`0` allocations per pointer move, synchronized `PRIMITIVE_LOW_TICK` haptic on bin boundary crossing).

### 7.4 Zero Network-Blocking & Future v2.0 Sync Architecture

- **v1.0 Hard Guarantee:** `android.permission.INTERNET` is **not declared in `AndroidManifest.xml`**. Every write commits optimistically to RAM (`<1ms`) and durably to local SQLite WAL (`<2ms` on `Dispatchers.IO`). It is structurally impossible for a network stall to cause lag.
- **v2.0 Optional Sync & Study Rooms (Strictly Additive, Zero Offline Regression):**
  - **Already Baked Into v1.0 Schema:** UUIDv7 primary keys, `updated_at_ms`, and `deleted_at_ms` tombstones on all user tables.
  - **v2.0 Additive Migration (`DB v1 -> v2`):** Add a `sync_outbox(op_id, entity_type, entity_id, payload_json, created_at_ms)` table and `sync_cursor` metadata.
  - **Strict Boundary Rule:** UI and `TimerEngine` continue reading/writing **only** local Room SQLite. A separate `:core:sync` module pushes/pulls deltas asynchronously via `WorkManager` (`NetworkType.CONNECTED`, exponential backoff) using Last-Write-Wins per entity (and append-only immutable merge for `study_sessions`). Live study-room presence (optional) runs over an isolated WebSocket that never blocks timer start/stop or analytics rendering.
