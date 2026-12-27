# Contributing to Yet Another Study Tracker (YAST)

Thank you for your interest in contributing to **Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`). YAST is built as a fast, calm, local-first native Android study timer, habit tracker, and analytics instrument.

Before opening an issue or pull request, please review our **Strict Scope & Non-Goals** and **Engineering Guardrails** below so your work aligns with the architecture and ships smoothly.

---

## Strict Scope & Non-Goals

YAST is intentionally opinionated and minimal. Pull requests that introduce any of the following will be politely declined:

- **Local-First Forever (Zero Servers, Accounts, or Background Sync):** No cloud sync, user accounts, remote servers, social study rooms, leaderboards, or web views. `android.permission.INTERNET` is restricted *strictly* to user-initiated HTTPS-only iCal URL import (`android:usesCleartextTraffic="false"`), and `READ_CALENDAR` is requested *only* on demand for Phone Calendar import. Every release and debug build is audited by `:app:verifyManifestPermissions` to permanently block all 9 invasive OS/storage permissions.
- **Zero AI / LLM Features:** No AI study coaches, auto-planners, chat assistants, bundled ML models, or generative summaries. Every insight, trend, and schedule calculation in YAST is deterministic, auditable math.
- **Zero Focus-Lock / App-Blocking Permissions:** No `AccessibilityService`, `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, or "Allowed Apps" babysitting. YAST tracks your time cleanly without invasive OS surveillance.
- **Zero Pomodoro Mode:** Active UX supports **Stopwatch**, **Flowtime (Flowmodoro)**, and **Countdown** (`TimerMode.ACTIVE_MODES`). Do not re-add Pomodoro presets or UI controls (`TimerMode.POMODORO` exists strictly for backwards-compatible deserialization of legacy Room rows).
- **Zero Procedural / Synthetic Audio:** Audio relies strictly on genuine acoustic recordings — the 7 bundled Public Domain `.ogg` ambient and cue tracks in `app/src/main/res/raw/` (see [docs/AUDIO_LICENSES.md](docs/AUDIO_LICENSES.md)) and user-imported local audio files (`MP3`, `OGG`, `WAV`, `M4A`, `FLAC`) stored privately via `CustomAudioImporter`. No procedural noise generators or synthetic sound engines.
- **Zero Telemetry, Analytics SDKs, or Ads:** No crash-reporting trackers, billing libraries, virtual currencies, paywalled features, or guilt-driven streak mechanics.

---

## Prerequisites

| Requirement | Supported Version |
|---|---|
| **JDK** | **Eclipse Temurin JDK 21** (`JavaVersion.VERSION_21` / `JvmTarget.JVM_21`) |
| **Android SDK** | **Android 16 (API 36)** — `platforms;android-36`, `build-tools;36.1.0`, `platform-tools` |
| **Android Target Range** | `minSdk = 31` (Android 12+), `compileSdk = 36`, `targetSdk = 36` |
| **Build Toolchain** | Gradle Wrapper `9.7.0` · AGP `9.3.3` · Kotlin `2.4.21` · KSP `2.3.16` · Hilt `2.61` |

See [docs/BUILDING.md](docs/BUILDING.md) for full Linux/macOS and Windows PowerShell setup instructions.

---

## Engineering & UI/UX Guardrails

Every rule below comes directly from real-hardware profiling and crash analysis on physical Android devices (including mid-range Adreno 610 / Skia OpenGL GPUs):

1. **Always Use `.sp` for `letterSpacing` (Never `.em`):**
   - All `TextStyle` tokens in `StudyTrackerTypography` and feature composables must specify `letterSpacing` in `.sp` (never `.em`).
   - Material 3 `TextStyle.lerp` (e.g., `OutlinedTextField` floating labels interpolating between `bodyLarge` and `bodySmall`) throws `IllegalArgumentException: Cannot perform operation for Em and Sp` if units are mixed.
2. **Use Analytic `RoundedCornerShape` — Never `SquircleShape` Clip/Shadow on Skia OpenGL:**
   - Always obtain surface shapes from `StudyTrackerThemeTokens.shapes` (`RoundedCornerShape` / `CircleShape`, backed by `Outline.Rounded`) and draw Canvas rounded boxes with `drawStudySquircle` (which delegates to analytic `DrawScope.drawRoundRect`).
   - Never clip or cast shadows with generic Bezier `SquircleShape` `Outline.Generic` paths on Skia OpenGL — they trigger expensive MSAA stencil clip attachments and software shadow fallbacks that drop 120Hz frame budgets.
3. **Zero Root `Haze` Blur, Zero AGSL Shaders on Scroll Surfaces, and Zero `Modifier.composed`:**
   - Never attach a root `Haze` backdrop blur or AGSL `RuntimeShader` to primary scrolling lists, sheets, or cards. `FrostedSurface` defaults to zero-jank Satin Translucent Glass (`enableLiveBackdropBlur = false`) and `AgslSurfaceEffects` is disabled by default.
   - Never write `Modifier.composed` — implement custom modifiers with `Modifier.Node` (`ModifierNodeElement`) or lightweight draw/layout modifiers (`drawWithCache`, `layout`, `graphicsLayer`).
4. **Strict Non-Destructive Room Migrations & Immutable Schema History:**
   - Never call `fallbackToDestructiveMigration()` on `StudyTrackerDatabase`.
   - Never edit historical exported Room schema JSON files (`core/database/schemas/com.nibanus.studytracker.core.database.StudyTrackerDatabase/1.json`, `2.json`, `3.json`, `4.json`).
   - Every schema change must increment the database version, add an explicit SQL `Migration` to `DatabaseMigrations.ALL_MIGRATIONS`, commit the new exported `<version>.json` schema file, and add a dedicated SQL migration verification test (following `Migration1To2SqlTest`, `Migration2To3SqlTest`, and `Migration3To4SqlTest`).
5. **Jetpack Glance & R8 Full Mode Rules:**
   - Keep every Glance `Row` and `Column` strictly at `<= 10` direct children (Android `RemoteViews` layout inflation limit in Glance).
   - Preserve R8 Full Mode keep rules in `app/proguard-rules.pro` for `ActionCallback`, `GlanceAppWidgetReceiver`, `ListenableWorker`, `@EntryPoint`, `StudyTrackerDatabase_Impl`, and `@Serializable` model serializers/enums.
6. **Zero 1Hz StateFlow Spam & Tab Isolation:**
   - `TimerEngine.liveState` emits **only** on discrete state transitions (start, pause, resume, switch, break, stop). Live ticking clocks must render exclusively inside leaf composables using `MonotonicClock.elapsedRealtimeMs()`.
   - Keep off-screen tabs inert via placement-only `Modifier.tabVisibility` and active-tab-gated flow collection.

---

## Development Workflow

1. **Fork & Branch:** Fork the repository and create a focused branch from `main` (e.g., `fix/timeline-dst-label` or `perf/chronicle-canvas-cache`).
2. **Read the Architecture & Plan Docs:** Review [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and the relevant spec in `docs/plan/` before touching core state machines or schema code.
3. **Write Focused Tests:** Keep pure logic in `:core:model` (fast pure-JVM unit tests) and cover database, timer, design system, and ViewModel changes with unit tests in their owning modules.
4. **Verify Before Opening a PR:** Run the full verification suite locally (see below) and confirm zero new manifest permissions and a clean R8 benchmark build.

---

## Required PR Verification Commands

Every pull request must pass all 5 unit test suites (352 tests), both debug/release manifest permission audits (9 declared / 9 CI-blocked invasive permissions), and the R8-minified `benchmark` APK build.

### Linux / macOS

```bash
./gradlew \
  :core:model:test \
  :core:database:testDebugUnitTest \
  :core:designsystem:testDebugUnitTest \
  :core:timer:testDebugUnitTest \
  :app:testDebugUnitTest \
  :app:verifyManifestPermissions \
  :app:assembleBenchmark \
  --stacktrace
```

### Windows PowerShell

```powershell
.\gradlew.bat `
  :core:model:test `
  :core:database:testDebugUnitTest `
  :core:designsystem:testDebugUnitTest `
  :core:timer:testDebugUnitTest `
  :app:testDebugUnitTest `
  :app:verifyManifestPermissions `
  :app:assembleBenchmark `
  --stacktrace
```

> **Note:** `:app:verifyManifestPermissions` runs both `:app:verifyDebugManifestPermissions` and `:app:verifyReleaseManifestPermissions` and writes audit reports to `app/build/reports/manifest-permissions-*.txt`.

---

## Commit Message Convention

YAST follows [Conventional Commits](https://www.conventionalcommits.org/) with clear, lowercase prefixes:

- `feat:` — New user-facing feature aligned with YAST's local-first scope
- `fix:` — Bug fix or crash/data-integrity resolution
- `perf:` — Frame-time, startup, memory, or SQLite query optimization
- `design:` — Visual polish, typography, spacing, motion, or theme refinement
- `docs:` — Documentation, specs, templates, or inline KDoc updates
- `chore:` — Build toolchain, CI, dependency maintenance, or refactoring without behavioral change

Examples:

```text
fix(timer): cap elapsed recovery duration cleanly across reboot boundaries
perf(insights): cache chronicle spread text layouts in drawWithCache
docs: add architecture module dependency graph and backup format spec
```

---

## Code of Conduct & Pull Request Tips

- Keep pull requests small, focused, and easy to review — split unrelated refactors from feature or bug-fix PRs.
- Include before/after screenshots or frame-timing (`dumpsys gfxinfo`) numbers for visual or performance changes.
- Be respectful, direct, and constructive in issues and code reviews.
