# Building, Testing & Device Deployment Guide

This guide covers building **Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`) from source, running all 325 unit tests and manifest audits, installing on physical Android devices, and running Macrobenchmarks / Baseline Profile generation.

---

## 1. Requirements

| Component | Requirement |
|---|---|
| **JDK** | **JDK 21** — Eclipse Temurin 21 recommended (`JAVA_HOME` pointing to JDK 21) |
| **Android SDK** | API 36 (`platforms;android-36`), Build-Tools `36.1.0` (`build-tools;36.1.0`), Platform-Tools (`platform-tools`) |
| **Gradle** | Included via Wrapper (`9.7.0`, AGP `9.3.3`, Kotlin `2.4.21`) — no global Gradle install required |
| **Android Device** | Android 12+ (`minSdk = 31`, `targetSdk = 36`) for on-device deployment |

### Configure `local.properties`

Create an untracked `local.properties` file in the repository root pointing to your local Android SDK:

- **Linux / macOS:**
  ```properties
  sdk.dir=/Users/<you>/Library/Android/sdk
  ```
- **Windows:**
  ```properties
  sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
  ```

> **Important:** `local.properties`, `*.jks`, and `*.keystore` are listed in [`.gitignore`](../.gitignore). Keep signing keystores and machine-specific SDK paths strictly untracked — never commit them to Git.

---

## 2. Running Unit Tests (All 325 Tests Across 5 Modules)

YAST runs 325 JVM unit tests across `:core:model` (98), `:core:database` (44), `:core:designsystem` (37), `:core:timer` (29), and `:app` (117).

### Linux / macOS

```bash
./gradlew \
  :core:model:test \
  :core:database:testDebugUnitTest \
  :core:designsystem:testDebugUnitTest \
  :core:timer:testDebugUnitTest \
  :app:testDebugUnitTest \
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
  --stacktrace
```

---

## 3. Running the Manifest Permission Audit

Verifies both debug and release merged `AndroidManifest.xml` files against the 10-item Zero-Network & Zero-Invasive-Permissions policy (outputs reports to `app/build/reports/manifest-permissions-*.txt`):

### Linux / macOS

```bash
./gradlew :app:verifyManifestPermissions
```

### Windows PowerShell

```powershell
.\gradlew.bat :app:verifyManifestPermissions
```

---

## 4. Building APKs (Debug, R8 Benchmark & Release)

YAST uses a single clean build flavor with three build types in [`app/build.gradle.kts`](../app/build.gradle.kts):

- **`debug`** — Fast iterative development APK (not minified; do not use for 120Hz frame-budget profiling).
- **`benchmark`** — R8-minified, resource-shrunk, non-debuggable build identical in codegen to `release`, signed with the debug keystore for quick sideloading and Macrobenchmark profiling.
- **`release`** — Production R8 Full Mode minified & resource-shrunk APK (`app-release-unsigned.apk` until signed locally with your own keystore).

### Linux / macOS

```bash
# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug

# R8 Benchmark APK -> app/build/outputs/apk/benchmark/app-benchmark.apk
./gradlew :app:assembleBenchmark

# Unsigned Release APK -> app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew :app:assembleRelease
```

### Windows PowerShell

```powershell
# Debug APK -> app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:assembleDebug

# R8 Benchmark APK -> app\build\outputs\apk\benchmark\app-benchmark.apk
.\gradlew.bat :app:assembleBenchmark

# Unsigned Release APK -> app\build\outputs\apk\release\app-release-unsigned.apk
.\gradlew.bat :app:assembleRelease
```

> **Tip:** To inspect Compose compiler skippability and stability metrics, pass `-PcomposeCompilerReports=true` (reports write to `app/build/compose_compiler/`).

---

## 5. Side-Loading via ADB (Preserving Your Local Database)

Use `adb install -r -d` to install updated builds in place while preserving your local Room SQLite database (`study_tracker.db`) and DataStore preferences (requires matching signing keys — e.g., debug/benchmark with debug key, or release with your personal release keystore):

### Linux / macOS

```bash
adb devices -l
adb install -r -d app/build/outputs/apk/benchmark/app-benchmark.apk
adb shell am start -n com.nibanus.studytracker/.MainActivity
```

### Windows PowerShell

```powershell
adb devices -l
adb install -r -d app\build\outputs\apk\benchmark\app-benchmark.apk
adb shell am start -n com.nibanus.studytracker/.MainActivity
```

For local personal release keystore creation, `zipalign`, `apksigner`, and wireless ADB pairing commands, see [`docs/plan/06-device-qa-runbook.md`](plan/06-device-qa-runbook.md).

---

## 6. Macrobenchmark & Baseline Profile Workflow (`:benchmark`)

The `:benchmark` module profiles the non-debuggable, R8-minified `benchmark` build type on a physical Android 12+ device (`StartupBenchmark`, `ScrollAndScrubBenchmark`, and `BaselineProfileGenerator`). Keep the screen unlocked and the device cool during benchmark runs.

### Run Startup & 120Hz Scroll/Scrub Macrobenchmarks

**Linux / macOS:**

```bash
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.StartupBenchmark

./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.ScrollAndScrubBenchmark
```

**Windows PowerShell:**

```powershell
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.StartupBenchmark"

.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.ScrollAndScrubBenchmark"
```

### Regenerate `app/src/main/baseline-prof.txt`

On Android 13+ (or rooted Android 12), run `BaselineProfileGenerator` and copy the generated `*-baseline-prof.txt` from `benchmark/build/outputs/connected_android_test_additional_output/` into `app/src/main/baseline-prof.txt`:

**Linux / macOS:**

```bash
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.BaselineProfileGenerator
```

**Windows PowerShell:**

```powershell
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.BaselineProfileGenerator"
```

Refer to [`docs/plan/06-device-qa-runbook.md`](plan/06-device-qa-runbook.md) for the complete copy-and-verify Baseline Profile steps, `dumpsys gfxinfo` 120Hz verification, and release-signing runbook.
