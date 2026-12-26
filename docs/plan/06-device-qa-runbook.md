# 06 — Physical Device QA, Release Signing & Benchmark Runbook (Windows PowerShell)

> **App:** **Nibanus's Study Tracker** (`com.nibanus.studytracker`) · `minSdk = 31` (Android 12+) · `targetSdk = 36`  
> **Host Toolchain (Verified):** Windows PowerShell 5.1 · `ANDROID_HOME=C:\Users\PCPV\AppData\Local\Android\Sdk` · `build-tools\36.1.0` · `JAVA_HOME=C:\Users\PCPV\scoop\apps\temurin21-jdk\current`

Run every command below from `d:\MyOwnTimer`. Define shortcuts once per PowerShell session so Windows never resolves an unrelated `adb.exe`:

```powershell
$Sdk = "C:\Users\PCPV\AppData\Local\Android\Sdk"
$Adb = "$Sdk\platform-tools\adb.exe"
$BuildTools = "$Sdk\build-tools\36.1.0"
$Pkg = "com.nibanus.studytracker"
```

---

## 1. 15-Second Android 12+ Wireless Debugging (or USB) + Install

**Wireless Debugging (same Wi-Fi, zero cables):**
1. On phone: **Settings → Developer options → Wireless debugging (ON)** → tap **Pair device with pairing code**.
2. Pair once, connect using the main Wireless debugging IP:Port, and install:

```powershell
& $Adb pair 192.168.1.42:37123        # Enter 6-digit pairing code when prompted
& $Adb connect 192.168.1.42:41289     # Main Wireless debugging IP:Port
& $Adb devices -l                     # Confirm "device" (not "unauthorized")

.\gradlew.bat :app:assembleDebug :app:verifyManifestPermissions
& $Adb install -r app\build\outputs\apk\debug\app-debug.apk
& $Adb shell am start -n "$Pkg/.MainActivity"
```

**USB Alternative:** Enable **USB debugging**, plug in USB-C, tap **Always allow from this computer**, verify `& $Adb devices -l`, and run the same `adb install -r` command.

---

## 2. Local Personal Release APK Signing (R8 Full Mode, `< 12 MB`)

Release builds ship minified + resource-shrunk with zero `INTERNET` permission and zero invasive permissions.

### Option A: One-Time Keystore + Local `apksigner` (No Gradle File Changes Needed)

```powershell
# 1. Create a personal signing keystore once (keep outside the git repo!)
$Keystore = "$env:USERPROFILE\.android\nibanus-studytracker-release.jks"
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v `
  -keystore $Keystore -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 10000 `
  -alias studytracker

# 2. Build unsigned R8 release APK + audit merged permissions
.\gradlew.bat :app:assembleRelease :app:verifyManifestPermissions

# 3. Zipalign, sign, verify signature, check < 12 MB SLA, and install
$Unsigned = "app\build\outputs\apk\release\app-release-unsigned.apk"
$Aligned  = "app\build\outputs\apk\release\app-release-aligned.apk"
$Signed   = "app\build\outputs\apk\release\studytracker-v1.0.0-release.apk"

& "$BuildTools\zipalign.exe" -f -v -p 4 $Unsigned $Aligned
& "$BuildTools\apksigner.bat" sign --ks $Keystore --ks-key-alias studytracker --out $Signed $Aligned
& "$BuildTools\apksigner.bat" verify --verbose $Signed
"{0:N2} MB" -f ((Get-Item $Signed).Length / 1MB)   # Gate: < 12.00 MB
& $Adb install -r $Signed
```

### Option B: Automatic Gradle Release Signing (Optional Local Config)
Add untracked keystore credentials to `local.properties` (`RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) and wire `signingConfigs.create("release")` in `app/build.gradle.kts` when you want `.\gradlew.bat :app:assembleRelease` to emit a signed APK directly. Never commit `.jks` files or `local.properties`.

---

## 3. Physical 120Hz Device QA Verification Matrix

Execute against the **signed release (or `benchmark`) build** — never judge 120Hz smoothness on a debug build!

### 3.1 120Hz HWUI Frame Budget (`P99 <= 8.33 ms`, UI Thread `< 4.0 ms`)

```powershell
# Clear counters, then perform a 15-second interaction pass:
# (1) Today subject fling, (2) Capsule <-> Focus Mode drag morph,
# (3) 24h Timeline pinch-zoom, (4) 5s continuous Insights chart scrub.
& $Adb shell dumpsys gfxinfo $Pkg reset

# Capture aggregated frame percentiles + raw framestats after the pass:
& $Adb shell dumpsys gfxinfo $Pkg framestats | Select-Object -First 45
```

- **Pass Bar:** `95th percentile <= 8ms`, `99th percentile <= 8.33ms` (120Hz), `Janky frames < 1%`, zero red bars with **Developer options → Profile HWUI rendering → On screen as bars**.

### 3.2 Dark / Light & Pure OLED Smear Check

```powershell
& $Adb shell cmd uimode night yes     # Default Obsidian Studio (#090A0D ground, zero scroll smear)
& $Adb shell cmd uimode night no      # Alabaster Paper light mode + adaptive starter flips
```

- Verify in a dark room at low brightness: scrolling Today/Insights over `#090A0D` shows zero purple OLED black-smear; Focus Mode / Calm OLED Dim drops to true `#000000`, auto-dims after 60s, shifts subtly at minute rollover (`±12dp / ±16dp`), and consumes the first wake tap without pausing the timer.

### 3.3 Font Scale (`1.3×` / `1.5×`) & Reduced Motion Stress Pass

```powershell
# Font scale overflow check (zero clipped subjects, zero wrapped HH:MM:SS clocks, >=48dp hits)
& $Adb shell settings put system font_scale 1.3
& $Adb shell settings put system font_scale 1.5
& $Adb shell settings put system font_scale 1.0    # Always restore!

# Reduced Motion check (Capsule <-> Focus cross-fade, zero overshoot, zero stuck states)
& $Adb shell settings put global animator_duration_scale 0
# Also toggle Studio -> Reduce Transparency ON (Tier C solid surfaces + 1dp hairline)
& $Adb shell settings put global animator_duration_scale 1   # Always restore!
```

### 3.4 TalkBack & Notification / Widget Sanity Check
- Enable **Settings → Accessibility → TalkBack** and start a timer:
  - **Pass Bar:** Clock does **NOT** announce every ticking second (zero 1Hz `LiveRegion` spam); focusing the clock reads subject + elapsed time cleanly; state transitions (*started / paused / break*) announce once; Insights & Timeline Canvas views expose virtual semantic summaries; every button/row hit area is `>= 48×48dp`.
- Lock screen & shade check: verify Ongoing Chronometer ticks natively with zero wakeups; test `2×1` Compact Pill and `4×2` Today Command Center Glance widgets start/pause/switch timers without an Activity flash.

---

## 4. `:benchmark` Macrobenchmarks & Hardware-Tuned `baseline-prof.txt`

The `:benchmark` module runs against the R8-minified, non-debuggable `benchmark` build type (identical codegen to `release`). Keep the phone screen unlocked and unplugged (or cool) during runs.

### 4.1 Run Cold-Start & 120Hz Scroll/Scrub Macrobenchmarks

```powershell
# Cold & warm startup TTID (< 300 ms SLA) — StartupBenchmark
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.StartupBenchmark"

# 120Hz Today fling, Timeline/10-Min Grid, Insights period+scroll, BottomNav switch — ScrollAndScrubBenchmark
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.ScrollAndScrubBenchmark"
```

Inspect HTML/JSON metric reports in `benchmark\build\outputs\connected_android_test_additional_output\benchmark\connected\`.

### 4.2 Regenerate Hardware-Tuned `app/src/main/baseline-prof.txt` (Android 13+ or Rooted Android 12)

```powershell
# 1. Capture live ART Startup + Baseline Profile across Today, Timeline, Insights, and Studio
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.BaselineProfileGenerator"

# 2. Copy the freshly pulled profile straight into :app (bundled into assets/dexopt/baseline.prof)
$LatestProfile = Get-ChildItem "benchmark\build\outputs\connected_android_test_additional_output" `
  -Recurse -Filter "*-baseline-prof.txt" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Copy-Item $LatestProfile.FullName "app\src\main\baseline-prof.txt" -Force
Write-Host "Updated app\src\main\baseline-prof.txt from $($LatestProfile.Name)"

# 3. Rebuild release APK to embed the new hardware-tuned profile and re-verify StartupBenchmark
.\gradlew.bat :app:assembleRelease :app:verifyManifestPermissions
```

---

## 5. Automated JVM Reliability Gate (Run Before Every Tag)

```powershell
.\gradlew.bat `
  :core:timer:testDebugUnitTest --tests "*TimerEngine72HourSoakTest" `
  :core:database:testDebugUnitTest --tests "*ThreeYearScaleStressTest" `
  :app:testDebugUnitTest --tests "*EndToEndWorkflowRegressionTest" `
  :app:verifyManifestPermissions
```
