# 05 — Consumer UI/UX Craft Upgrade & Flagship Polish Specification

> **Document Scope:** Wave 3A Consumer UI/UX Craft Research, Brutally Honest Phase 1–2 Visual Audit, and Phase 3 Implementation Blueprint for **Nibanus's Study Tracker** (`com.nibanus.studytracker`).
>
> **Guiding Standard:** Apple Fitness, Apple Health, Things 3, Flighty, Gentler Streak, and Linear. Every surface must feel physical, calm, responsive at 120Hz, and immediately rewarding to touch — never like "generic Material 3 boilerplate" or a flat developer utility.
>
> **Verified Toolchain Baseline:** `minSdk = 31` (Android 12+), `compileSdk = targetSdk = 36`, Kotlin `2.4.21`, AGP `9.3.3`, Compose BOM `2026.06.01` (`ui 1.11.4`, `material3 1.4.0`), Haze `1.7.2`.
>
> **Strict Performance & Architecture Invariants Preserved:**
> - **Zero 1Hz parent recomposition:** Ticking clocks stay strictly inside leaf composables (`LiveTodayTotalText`, `LiveSessionClockText`, `LiveSubjectDurationText`).
> - **Bounded Blur Budget (`<= 20.dp`):** Live GPU backdrop blur (`FrostedSurface`) remains restricted strictly to the 3 floating chrome surfaces (*Living Chronometer Capsule*, *Floating Bottom Navigation Dock*, *Chart Inspection Tooltip*) — never on scrolling `LazyColumn` cards or modal bottom sheets.
> - **Draw-Phase 120Hz Physics:** Scrubbing, sliding indicators, press compression, and AGSL specular rims execute in the Draw / `graphicsLayer` phase with zero per-frame allocations.

---

## 1. Vetted Library Recommendations & Bespoke-vs-Library Matrix

Every coordinate below was live-verified against Maven Central and checked against our exact **`compileSdk = 36` + Kotlin `2.4.21` + Compose BOM `2026.06.01`** baseline. We add **only 2 tiny, zero-bloat libraries (~80 KB combined)** where library geometry/animation math genuinely saves weeks, and intentionally choose **bespoke Compose Canvas / AGSL** where third-party libraries compromise visual craft, bloat DEX, or break our 120Hz/Haptic contracts.

### 1.1 Live-Verified Dependency Decision Matrix

| Capability | Decision | Live-Verified Maven Coordinate | Compatibility (`compileSdk 36` / Kotlin `2.4.21`) | Rationale |
|---|---|---|---|---|
| **G2 Continuous Squircles** | **ADOPT** | `com.stoyanvuchev:squircle-shape:5.5.0` *(or `squircle-shape-android:5.5.0`)* | **Verified Compatible** (`minSdk >= 23`, `compileSdk 35/36`, Kotlin 2.x, Compose 1.7+, released Dec 2026) | Drop-in `CornerBasedShape` (`SquircleShape(radius, cornerSmoothing)`) + `drawSquircle()` Canvas helper. Eliminates the abrupt circular-arc kink of `RoundedCornerShape` across all cards, sheets, capsules, and docks (~35 KB). *(Runner-up: `io.github.kyant0:shapes:1.2.1`, which superseded deprecated `io.github.kyant0:capsule:2.1.4`; `squircle-shape:5.5.0` wins on API maturity, `CornerSmoothing` presets, and built-in `drawSquircle` Canvas support.)* |
| **Smooth Drag-to-Reorder** | **ADOPT** | `sh.calvin.reorderable:reorderable:3.1.0` | **Verified Compatible** (Kotlin 2.x, modern Compose `Modifier.animateItem()`, Maven Central) | Replaces the teleporting row swaps in `SubjectManagerSheet` with native spring-animated neighbor displacement (`Modifier.animateItem()`), edge auto-scroll inside `LazyColumn`, and clean callbacks wiring directly into `HapticEngine.reorderLift/Swap/Drop` (~45 KB). |
| **Frosted / Liquid Glass** | **KEEP `1.7.2` + Bespoke API 33+ AGSL** | `dev.chrisbanes.haze:haze:1.7.2` *(already installed; optional patch `1.7.3`)* | **STAY ON 1.7.x!** Live check confirmed **Haze `2.2.0` requires `compileSdk = 37` + Compose `1.12.1`**, which conflicts with `compileSdk = 36`. | Keep Haze `1.7.2` for rock-solid backdrop capture + blur (`<= 20.dp`), and layer a **<80 LOC API 33+ AGSL `RuntimeShader`** directly in `FrostedSurface` for luminous optical specular edge refraction, subtle chromatic vibrancy, and anti-banding micro-grain (with crisp `Brush` fallback on API 31–32). *(Watch item for future `compileSdk 37` bump: Haze `2.2.0` `haze-glass` or `io.github.kyant0:backdrop:2.0.2`.)* |
| **Charts, Rings & Heatmaps** | **BESPOKE `drawWithCache` Canvas** | *Rejected:* `com.patrykandpatrick.vico:compose:3.4.0`, `io.github.ehsannarmani:compose-charts:1.0.0` | Both compile on `compileSdk 36`, **intentionally skipped** | Vico `3.4.0` (multiplatform rewrite) excels at generic business Cartesian charts, and ComposeCharts `1.0.0` targets quick dashboards — **neither** delivers: (1) Apple-Fitness >100% overlap-shadow conical sweep rings, (2) 24×6 proportional slice timetables, (3) 53×7 OKLCH heatmaps with instant subject-filter morphing, (4) draw-phase-only 120Hz scrub hairlines with sibling dimming + `FrostedSurface` pill tooltips + `HapticEngine.scrubTick(emphasis)`. Bespoke Canvas saves ~400–600 KB DEX and achieves true Apple Health craft. |
| **Rolling Odometer Digits** | **BESPOKE `:core:designsystem`** | Pure Compose `animation` (`AnimatedContent`) | 100% native | ~75 LOC per-character direction-aware spring transitions with strict `tnum, lnum`, optional dimmed `:SS` suffix, and instant `LocalPrefersReducedMotion` snap. Zero external deps. |
| **Ruler, Wheel & Pill Sliders** | **BESPOKE `:core:designsystem`** | *Rejected:* `WheelPickerCompose` / `RulerKit` (JitPack), `darkokoa/compose-datetime-wheel-picker` | JitPack fragility & rigid styling avoided | Native `rememberSnapFlingBehavior` + `drawWithCache` Canvas + `HapticEngine.scrubTick()` yields Leica/Braun-caliber vernier rulers, inline cylindrical time wheels, and Apple Control-Center pill sliders that obey all 6 starter themes + Dynamic Color seamlessly. |
| **Material 3 `1.4.0` Features** | **SELECTIVE ADOPTION** | `androidx.compose.material3:material3` (`1.4.0` via BOM `2026.06.01`) | Already installed | **Adopt:** Stable `Text(..., autoSize = TextAutoSize.StepBased(...))` on hero clocks (`FocusModeScreen`, `LandscapeDeskClockLayout`) so `100:00:00` or 1.3× font scale never clips! **Skip:** Experimental M3 Expressive polygon-blob loaders (`ExperimentalMaterial3ExpressiveApi`) — playful blobby shapes clash with our calm horology aesthetic. |

### 1.2 Exact `gradle/libs.versions.toml` Additions (Wave 3B)

```toml
[versions]
squircleShape = "5.5.0"
reorderable = "3.1.0"

[libraries]
squircle-shape = { group = "com.stoyanvuchev", name = "squircle-shape", version.ref = "squircleShape" }
reorderable = { group = "sh.calvin.reorderable", name = "reorderable", version.ref = "reorderable" }
```

- Wire `implementation(libs.squircle.shape)` into `:core:designsystem` (re-exposed cleanly via `StudyTrackerShapes` so `:app` screens never import raw library types directly!).
- Wire `implementation(libs.reorderable)` into `:app` (for `SubjectManagerSheet` and future reorderable lists).

---

## 2. Design System Craft Upgrades (`:core:designsystem`)

All 6 primitives below live in `core/designsystem/src/main/kotlin/com/nibanus/studytracker/core/designsystem/` so every Phase 1, 2, and 3 screen inherits consumer-flagship polish automatically.

### 2.1 Continuous G2 Squircle Shape System (`theme/StudyTrackerShapes.kt`)

Replace hard circular `RoundedCornerShape(...)` across the entire app with a tokenized `StudyTrackerShapes` provided via `LocalStudyTrackerShapes` and mapped directly into `MaterialTheme(shapes = ...)`.

- **Tokens (`@Immutable data class StudyTrackerShapes`):**
  - `chip: CornerBasedShape` — `10.dp` (Balanced), `CornerSmoothing.Medium` (`67%`)
  - `control: CornerBasedShape` — `14.dp` (Balanced), `CornerSmoothing.Medium`
  - `card: CornerBasedShape` — `20.dp` (Balanced), `CornerSmoothing.High` (`80%` — Apple iOS superellipse feel)
  - `sheet: CornerBasedShape` — `topStart = 28.dp, topEnd = 28.dp, bottomStart = 0.dp, bottomEnd = 0.dp`, `CornerSmoothing.High`
  - `capsule: CornerBasedShape` — `28.dp`, `CornerSmoothing.High`
  - `dock: CornerBasedShape` — `32.dp`, `CornerSmoothing.High`
  - `tile: CornerBasedShape` — `8.dp` (Timeline blocks / Heatmap cells), `CornerSmoothing.Medium`
- **Theme Studio Integration:** `StudyTrackerShapes.fromProfile(profile: CornerProfile, radiusScale: Float, continuousCorners: Boolean)` scales radii cleanly across `SHARP` (`0.5×`), `BALANCED` (`1.0×`), and `SOFT` (`1.35×`), and gracefully falls back to `CornerSmoothing.None` when `continuousCorners == false`.
- **Canvas Helper:** Expose `DrawScope.drawStudySquircle(...)` wrapping `squircle-shape`'s `drawSquircle` for Timeline study blocks and Insights chart bars/cards.

### 2.2 Rolling Odometer Digits (`components/RollingTabularText.kt`)

Replaces static snapping text on hero readouts with flight-board / Apple Clock vertical spring inertia while preserving **100% zero-parent-recomposition** leaf isolation!

- **API Contract:**
  ```kotlin
  @Composable
  fun RollingTabularText(
      textProvider: () -> String,
      modifier: Modifier = Modifier,
      style: TextStyle = StudyTrackerThemeTokens.typography.todayHeroTimer,
      color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
      rollUpOnIncrease: Boolean = true, // true for count-up, false for countdown!
      dimTrailingSeconds: Boolean = false,
      secondsAlpha: Float = 0.48f,
      autoSizeMinFontSize: TextUnit? = null,
  )
  ```
- **Micro-Interaction Engineering:**
  1. Split `text` into per-slot characters (`0..lastIndex`), keyed by **slot position from the right** (`indexFromRight = text.length - 1 - index`) so growing from `9:59` → `10:00` doesn't reshuffle existing rightmost digit slots!
  2. Static punctuation (`:`, `.`, `+`, `-`, `%`) renders without `AnimatedContent` overhead.
  3. Each changing digit animates via `AnimatedContent` with **critically-tuned spring** (`spring(dampingRatio = 0.86f, stiffness = 720f)` ~160ms) sliding `±65%` of line height + fast `fadeIn(90ms)` / `fadeOut(70ms)`, using `SizeTransform(clip = false)` and an outer `Modifier.clipToBounds()` so digits cleanly emerge/vanish through an invisible horology aperture without ever clipping horizontally!
  4. **Direction Semantics:** Count-up timers roll **upward** (new digit enters from bottom); Countdown / Pomodoro remaining timers roll **downward** (new digit enters from top).
  5. **Dimmed Seconds Hierarchy (`dimTrailingSeconds = true`):** For `HH:MM:SS` hero clocks on `TodayScreen` and `FocusModeScreen`, renders `HH:MM` at `100%` `inkPrimary` and `:SS` at `secondsAlpha` (`0.48f`) — dramatically calming visual anxiety while keeping live motion unmistakable.
  6. **Power & Accessibility Guards:** When `LocalPrefersReducedMotion.current == true` OR inside `CalmOledDimOverlay` (`isDimMode`), bypasses `AnimatedContent` completely and renders plain `TabularFormattedText` (zero animation frames, maximum OLED battery efficiency).
  7. **Material 3 `1.4.0` Auto-Sizing Guard:** On `FocusModeScreen` and `LandscapeDeskClockLayout`, wrap non-rolling fallback or measure slot width with `TextAutoSize.StepBased(minFontSize = 36.sp, maxFontSize = style.fontSize, stepSize = 2.sp)` so `100:00:00` or 1.3× font scale never clips!

### 2.3 Optical Frosted Glass Upgrade: API 33+ AGSL Specular Rim & Surface Grain (`components/FrostedSurface.kt`)

Upgrades `FrostedSurface` (still strictly bounded to the 3 floating chrome surfaces and hard-capped at `<= 20.dp` Haze `1.7.2` blur) from "tinted flat box" to tactile optical glass:

- **3-Layer Glass Stack (Tier A `GPU_FROSTED`):**
  1. **Backdrop Capture & Blur:** Existing Haze `1.7.2` `hazeEffect(state, style)` with `blurRadius <= 20.dp` and theme-aware tint alpha (`0.68f` dark / `0.76f` light — slightly clearer than current `0.72f/0.78f` so underlying subject colors softly bloom through!).
  2. **API 33+ AGSL Optical Rim & Static Film Grain (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU`):**
     - A tiny, **static (zero continuous `uTime` loop = zero idle GPU drain!)** AGSL `RuntimeShader` drawn via `drawWithCache` (`ShaderBrush(shader)`) inside `FrostedSurface`:
       - **Micro-Grain (1.8%–2.5% luminance dither):** Deterministic pixel hash (`fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453)`) eliminates 8-bit gradient banding on dark OLED panels and gives frosted surfaces a subtle physical matte-glass tooth.
       - **Directional Specular Fresnel Rim:** Computes normalized SDF proximity to the top & side edges to paint an ultra-fine luminous top-edge catchlight (`0.26` alpha dark / `0.90` alpha light) that gracefully tapers to `0.06` at the bottom edge, plus an optional **ambient accent glow bleed** (e.g., `subjectSlot.glow` at `12%` alpha radial bloom on the leading edge of `LivingChronometerCapsule` when a timer is actively running!).
     - **API 31–32 Fallback:** Crisp multi-stop `Brush.verticalGradient` specular rim + subtle `Brush.radialGradient` leading ambient tint — looks 95% identical with zero crash risk.
  3. **Outer Ambient Contact Shadow:** On light themes (`!palette.isDark`), adds a soft `shadow(elevation = 10.dp, shape = shape, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.10f))` so floating dock and capsule detach physically from warm Alabaster/Washi paper! On dark themes, relies on the specular top rim + deep subtle `4.dp` shadow for physical separation over scrolling content.

### 2.4 Conical Glow Activity Ring (`components/ConicalActivityRing.kt`)

Flagship Apple-Fitness-grade progress ring primitive for **Today Hero**, **Insights Daily Target**, **Per-Subject Mini Rings**, and **Chronometer Ring Focus Face**:

- **Rendering Pipeline (`drawWithCache` + Draw-Phase `Animatable<Float>`):**
  1. **Recessed Track:** Full 360° circle in `accentColor.copy(alpha = if (isDark) 0.16f else 0.12f)` with crisp `0.5.dp` inner hairline option.
  2. **Conical Sweep Gradient (`Brush.sweepGradient`):** Rotated `-90°` (`rotate(-90f)`) so the arc originates at 12 o'clock and transitions smoothly from a deeper tonal base (`startColor`) to a luminous leading highlight (`endColor`, +10% OKLCH lightness).
  3. **> 100% Overflow Lap Craft:**
     - When `progress <= 1.0f`: draws single sweep arc (`0°..360° × progress`) with `StrokeCap.Round`.
     - When `progress > 1.0f`: draws full base lap, then draws the overflow lap (`(progress % 1f) * 360f`) on top, preceded at the leading tip coordinate `(cx + r*cos(θ), cy + r*sin(θ))` by a soft **leading-tip drop shadow** (cached native `Paint` with `BlurMaskFilter(strokePx * 0.45f, Blur.NORMAL)` at `0.38f` alpha, offset slightly behind the leading cap angle) followed by a crisp luminous cap dot so the ring unmistakably spirals over itself!
  4. **Physics:** Sweeps in on entry/range-change with `spring(dampingRatio = 0.90f, stiffness = 260f)` (weighted finish, zero cheap bounce); snaps instantly under `LocalPrefersReducedMotion`.
  5. **Sizes Supported:**
     - `Hero (132.dp, stroke 14.dp)` — Insights Daily Target Hero
     - `Compact (48.dp, stroke 5.dp)` — Today Hero beside the rolling daily clock
     - `Micro (24.dp, stroke 2.5.dp)` — Per-subject goal indicator on Insights / Today rows

### 2.5 Tactile Consumer Input Controls (`components/TactilePickers.kt`)

Eliminates robotic `[-]`/`[+]` button tapping and jarring stock Material dialogs across Settings, Session Editor, Subject Editor, and Theme Studio:

1. **`TactileRulerPicker` (Horizontal Precision Horology Vernier Dial):**
   - **Visual:** Clean horizontal tick tape (`Canvas` via `drawWithCache` inside `LazyRow` + `rememberSnapFlingBehavior` or direct gesture `Animatable` fling decay) with major ticks (every 5th step, `18.dp` tall, `tnum` label underneath), minor ticks (`9.dp` tall, `inkTertiary`), a fixed center luminous accent needle (`2.dp` wide, rounded cap), edge horizontal alpha fade mask (`graphicsLayer(compositingStrategy = Offscreen)` + `BlendMode.DstIn` gradient), and a `RollingTabularText` readout centered above!
   - **Haptics:** Fires `haptic.scrubTick()` on every minor tick crossing and `haptic.modeDetent()` on major ticks (e.g., every 15m / 30m / 1h), rate-limited cleanly by `HapticThrottle`.
   - **Accessibility:** Supports TalkBack `adjustable` semantics (volume-key / swipe-up-down increment & decrement) + optional quick-preset chips directly beneath.
   - **Where Used:** `TimerSettingsSheet` (Pomodoro Focus, Break, Countdown, Day-Reset), `SubjectEditorSheet` (Daily & Weekly Goals), `DDayGoalsSheet` (Target Total Hours), `StudioScreen` (Blur Radius `0..20dp`, Corner Radius Scale).

2. **`TactileWheelTimePicker` (Inline 3D Cylindrical `HH : MM` Wheel):**
   - **Visual:** Two side-by-side snapping `LazyColumn` drums (`00..23` and `00..59`) with `rememberSnapFlingBehavior`, a soft central selection highlight pill (`palette.interactive` + `0.5.dp` top/bottom hairlines), and draw-phase `graphicsLayer` cylindrical perspective (`rotationX`, `scaleY`, `alpha` tapering smoothly away from the center row).
   - **Haptics:** `haptic.scrubTick()` on every row detent crossing.
   - **Where Used:** Inline expandable drawer inside `SessionEditorSheet` when tapping Start or End time — completely replacing the jarring `AlertDialog(TimePicker)`!

3. **`TactilePillSlider` (Apple Control-Center Capsule Slider):**
   - **Visual:** `38.dp`-tall full-capsule track (`palette.interactive`, `0.5.dp` hairline border) filled horizontally with `palette.accent` (or subject/luminance gradient), displaying the setting title on the left and a live `tnum` value pill on the right *inside* the slider track with automatic contrast inversion across the fill boundary! Scales slightly (`1.015f` vertical bloom) while dragging.
   - **Haptics:** `haptic.scrubTick()` every 5% step + `haptic.modeDetent()` at min/max/default detents.
   - **Where Used:** `TimerSettingsSheet` (Dim Clock Luminance with live dark OLED preview inside the track!), `SessionEditorSheet` (Split Session scrubber overlaid directly onto a miniature colored bar of the session showing actual pause cutouts!), and `StudioScreen` (Blur Radius, Floating Opacity, Dim Luminance).

### 2.6 Hold-to-Confirm Safety Ring (`components/HoldToConfirmButton.kt`)

Protects long study sessions from accidental 1-tap Stops while remaining fast (`600 ms`) and deeply physical:

- **Mechanics:**
  - Press-and-hold drives a `Canvas` circular progress ring around the Stop button perimeter (`0f → 1f` over `600 ms` linear fill) with rising `haptic.holdTick(progress)` ticks at `25%`, `50%`, `75%` and a decisive `haptic.timerStop()` + subtle scale punch at `100%`.
  - Releasing early snaps the ring back via `SpringSettle` and shows a gentle inline non-modal micro-hint (`"Hold to save & stop"` for `1.8s`, zero intrusive dialog!).
  - **Accessibility Guard:** When TalkBack / Switch Access is active (`AccessibilityManager.isTouchExplorationEnabled`), automatically permits single-tap activation with an explicit `"Stop and save session"` confirmation action so motor/screen-reader users are never blocked.

---

## 3. Brutally Honest Consumer UX Audit & Existing Screen Polish Hit-List

Below are the **10 highest-impact consumer UX gaps** discovered by reading our actual Phase 1 & Phase 2 Kotlin UI files (`MainShell.kt`, `TodayScreen.kt`, `LivingChronometerCapsule.kt`, `FocusModeScreen.kt`, `TimerLeafComponents.kt`, `TimerSettingsSheet.kt`, `TodayPlannerSection.kt`, `SubjectEditorSheet.kt`, `SubjectManagerSheet.kt`, `DDayGoalsSheet.kt`, `TimelineScreen.kt`, `ContinuousTimelineCanvas.kt`, `TenMinuteGridView.kt`, `SessionEditorSheet.kt`), ordered by immediate consumer impact.

### Hit #1 — `FloatingBottomNavBar` Feels Static & Flat (`MainShell.kt:357-425`)
- **What's wrong right now:** In `FloatingBottomNavBar`, selecting a tab hard-snaps `.background(if (isSelected) palette.accentContainer else Color.Transparent)` with zero sliding indicator, zero icon/label color interpolation, and circular `RoundedCornerShape(32.dp)` corners. Because the dock sits on screen 90% of the time, this immediately telegraphs "indie dev app."
- **Surgical Upgrade:**
  - Switch container to `StudyTrackerThemeTokens.shapes.dock` (`SquircleShape(32.dp, High)`) + upgraded AGSL specular rim `FrostedSurface`.
  - Add a **draw-phase sliding spring capsule indicator** (`Animatable<Float>` driven by `StudyTrackerMotion.SpringDetent`, drawn in `drawBehind` exactly like `SegmentedPillBar`) with a whisper-thin top specular rim (`0.5.dp`) so switching tabs glides like physical glass!
  - Smooth icon/label color via `animateColorAsState(160ms)` + subtle `1.06f` active icon lift.

### Hit #2 — `TodayHeroSection` Progress Bar & Percentage Freeze While Studying (`TodayScreen.kt:918-997`)
- **What's wrong right now:** While a timer is actively running, `LiveTodayTotalText` ticks every second (`01:42:18`), **but the daily goal percentage (`42% · 4h`) and the 4dp multi-segment progress bar beside/below it read ONLY `todayCommittedTotalMs` / `subjects` and sit completely frozen until you press Stop!** Also, the hero sits bare on `palette.ground` without an emotional focal anchor or rolling digits.
- **Surgical Upgrade:**
  - Upgrade `LiveTodayTotalText` on `TodayHeroSection` to use **`RollingTabularText`** with `dimTrailingSeconds = true` (`04:32` bold crisp + `:18` at `48%` alpha).
  - Add a compact **`48.dp` `ConicalActivityRing`** (with >100% overflow shadow!) right next to the hero clock showing live goal progress, updating inside a lightweight leaf composable (every `15s` or `1%` delta while running — zero parent recomposition!).
  - Feed the active subject's live elapsed delta into a leaf `LiveMultiSegmentProgressBar` (height bumped from `4.dp` → `6.dp` with soft `1.5.dp` segment gaps and squircle end-caps) so the colored bar visibly grows in real time!

### Hit #3 — Accidental 1-Tap Stop Danger & Missing Visual Presence on `LivingChronometerCapsule` (`LivingChronometerCapsule.kt:120-366`)
- **What's wrong right now:**
  1. Tapping the `Stop` icon (`LivingChronometerCapsule.kt:340`) immediately terminates a multi-hour session with zero confirmation or hold safety!
  2. The capsule has no visual grabber cue showing users it can be swiped up to enter Focus Mode, no subtle subject-color ambient glow on the leading edge, and no Pomodoro/Countdown progress hairline along the bottom rim.
- **Surgical Upgrade:**
  - Wrap the Stop icon in **`HoldToConfirmButton` (600 ms ring)** — or show a compact `"Hold to stop"` pill cue on accidental tap!
  - Upgrade capsule shape to `StudyTrackerThemeTokens.shapes.capsule` (`SquircleShape(28.dp, High)`) + add a subtle **leading-edge radial subject glow** (`subjectSlot.glow` @ `14%` alpha) inside `FrostedSurface` when running.
  - Add a sleek **`20.dp × 2.5.dp` top-center pill handle** (`inkTertiary @ 35%`) signaling upward drag affordance, plus a **`2.dp` bottom-edge live progress hairline** when running Pomodoro / Countdown / Break!
  - Keep `LiveSessionClockText` crisp tabular (non-rolling on the tiny 16sp capsule to stay razor-clean, or subtle crossfade).

### Hit #4 — `FocusModeScreen` Lacks Room Atmosphere, Smooth Ring Craft & Quick Face Switching (`FocusModeScreen.kt` & `TimerLeafComponents.kt:366-435`)
- **What's wrong right now:**
  1. Awake `PortraitFocusLayout` drops stark digits onto flat `#000000` with zero ambient depth.
  2. `LiveChronometerRingCanvas` draws a flat `3.dp` single-color arc updating at choppy `500ms` jumps (`delay(500L)`), with no sweep gradient or leading-tip glow.
  3. Single-tap `Stop` (`FocusModeScreen.kt:801`) immediately kills a deep session without hold protection.
  4. Switching between `Swiss Minimalist` and `Chronometer Ring` requires collapsing Focus Mode, navigating to `Studio`, scrolling down, and returning!
- **Surgical Upgrade:**
  - **Ambient Subject Aura (Awake Mode Only):** Render a ultra-subtle radial bloom (`subjectSlot.accent` at `0.09f` center → `0f` at 65% radius, strictly disabled in `CalmOledDimOverlay` and when `oledTrueBlack` is strict) behind the centerpiece clock so the screen feels calm and alive like Apple Watch StandBy / Gentler Streak.
  - **Rolling Odometer Hero + `TextAutoSize.StepBased`:** Use `RollingTabularText(dimTrailingSeconds = true)` in awake Portrait/Landscape Focus Mode (bypassed automatically in Calm OLED Dim).
  - **Upgraded `ChronometerRingCanvas`:** Conical `Brush.sweepGradient` arc (`6.dp` stroke) + luminous leading tip halo + >100% overtime amber lap shadow + crisp 60-tick horology bezel where ticks illuminate as the arc passes them!
  - **Hold-to-Stop (`600 ms` circular fill ring)** on the Focus Mode Stop button.
  - **1-Tap Face Switcher Pill** (subtle icon next to Dim button or horizontal swipe on clock stage) cycling `Swiss Minimalist` ↔ `Chronometer Ring` right inside Focus Mode with `haptic.modeDetent()`.

### Hit #5 — `TodayScreen` Grouping, Breathing Room & Empty States (`TodayScreen.kt:405-765`)
- **What's wrong right now:**
  - Top strip puts `+ D-Day` as a lonely gray pill floating above the hero when no D-Day exists.
  - Subject rows and Task rows float directly on `palette.ground` with thin dividers — clean, but lacks the crisp figure-ground hierarchy of Things 3 / Apple Settings grouped inset surfaces.
  - Empty states (`subjects_empty`, `today_todos_empty`) are plain unstyled text lines.
- **Surgical Upgrade:**
  - **Inset Squircle Grouped Container:** Frame the Subjects list and Today's Tasks list inside single cohesive Level-1 `palette.raised` G2 squircle containers (`StudyTrackerThemeTokens.shapes.card`, `0.5.dp` hairline + subtle top specular edge), with `HairlineDivider(startIndent = 34.dp)` inside — zero nested cards, dramatically higher scannability!
  - Smooth active-subject row highlight using `animateColorAsState` (`220ms`) instead of instant snapping when switching subjects.
  - Tuck `+ D-Day` cleanly into the top-right header action or compact subtitle row when empty so the top strip only blooms when a pinned D-Day, Rest Day, or custom Day-Reset is actually active.
  - Add minimal geometric Canvas empty-state motifs (e.g., concentric hairline dial icon at `palette.accent @ 18%`) + clear single-tap CTA pill (`+ Create First Subject`, `+ Add Study Task`).

### Hit #6 — `TimerSettingsSheet` Repetitive Steppers & Generic Slider (`TimerSettingsSheet.kt:120-355`)
- **What's wrong right now:** Changing Pomodoro Focus from `25m` to `90m` requires 13 taps on `+`. `Dim Clock Luminance` uses a thin stock Material `Slider` with zero haptics.
- **Surgical Upgrade:**
  - Replace the 4 `SettingsStepperRow`s (Day-Reset Hour, Pomodoro Focus, Pomodoro Break, Countdown Default) with compact **expandable inline `TactileRulerPicker`s** (tapping the row value smoothly expands the gliding vernier ruler with `scrubTick()` haptics; quick preset chips like `25m · 45m · 50m · 60m` sit right above for 1-tap jumps!).
  - Replace the stock luminance `Slider` with **`TactilePillSlider`** embedding a live `#000000` mini clock preview (`12:45`) that dims/tints to Night Amber in real time as you drag!

### Hit #7 — `SessionEditorSheet` Stock `AlertDialog(TimePicker)` & Plain Split Slider (`SessionEditorSheet.kt:349-410`, `SplitSessionContent`)
- **What's wrong right now:** Tapping Start or End time throws a jarring Material radial `TimePicker` `AlertDialog` over the bottom sheet. The Split tab uses a bare Material `Slider` without showing *where* pauses sit inside the session.
- **Surgical Upgrade:**
  - Replace `AlertDialog(TimePicker)` with an **inline animated `TactileWheelTimePicker`** (`AnimatedVisibility(expandVertically)`) directly under the Start / End cards — zero modal-over-modal context break, instant live tabular duration & delta (`+15m` / `-10m`) updating as the wheel spins!
  - Upgrade Split Session with a **visual proportional session bar** (`Canvas` showing the session's colored active spans + hatched pause cutouts) directly integrated into the drag scrubber so users never accidentally drop a split point inside a pause!

### Hit #8 — `SubjectManagerSheet` Teleporting Row Swaps (`SubjectManagerSheet.kt:355-510`)
- **What's wrong right now:** Dragging a subject row works cleanly in stationary coordinates, but displaced neighbor rows **teleport instantaneously** to their new slots with zero spring animation, and the dragged row snaps its scale (`1.02f`) without smooth lift/drop easing or shadow elevation.
- **Surgical Upgrade:**
  - Migrate the active subjects list to **`sh.calvin.reorderable:reorderable:3.1.0`** inside a bounded `LazyColumn` using Compose's native `Modifier.animateItem(placementSpec = StudyTrackerMotion.springDetent())`!
  - Animate lifted card scale (`animateFloatAsState(1.025f)`), shadow elevation (`animateDpAsState(10.dp)`), and specular rim opacity while dragging — keeping our exact `HapticEngine.reorderLift()`, `reorderSwap()`, and `reorderDrop()` calls!

### Hit #9 — `ContinuousTimelineCanvas` Always Opens at `00:00` Empty Night Hours & Lacks Scrub Loupe (`ContinuousTimelineCanvas.kt`)
- **What's wrong right now:** On a normal study day starting at `08:30`, opening Timeline lands at `00:00`–`06:00` blank space every time. Study blocks are flat translucent rects without top catchlights, and there's no touch-scrubbing hairline cursor to read exact minute boundaries.
- **Surgical Upgrade:**
  - **Smart Auto-Scroll on Day Change:** Automatically scroll the outer viewport on initial load / day switch to `(firstBlockStartMinute - 45m).coerceAtLeast(0)` (or `now - 2h` on Today if empty) so the user's actual study work is front-and-center in frame 1!
  - **Tactile Porcelain Study Blocks:** Render study blocks with `drawStudySquircle(10.dp)`, a subtle vertical luminance gradient (`accent @ 26%` top → `accent @ 17%` bottom in dark; `19% → 12%` in light), and a `1.dp` top inner specular edge so blocks feel physical and layered.
  - **Press-and-Hold Vertical Scrub Cursor (120Hz Draw-Phase):** Long-press `110 ms` anywhere on the 24h timeline activates a horizontal `1.dp` accent hairline cursor with a floating `tnum` timestamp pill (`14:25`) + pinned top readout of the block/pause under your finger (`haptic.scrubTick()` every 10-minute notch).
  - **Horizontal Day-Swipe Navigation:** Support left/right swipe on the date header strip (with smooth `AnimatedContent` directional slide) to flip days one-handed!

### Hit #10 — `TenMinuteGridView` Missing Live Slot Pulse & Empty-State Craft (`TenMinuteGridView.kt`)
- **What's wrong right now:** On Today, the 24×6 grid doesn't mark the current 10-minute slot, and switching days hard-snaps all 144 cells with zero visual rhythm.
- **Surgical Upgrade:**
  - Highlight the **current live 10-minute cell** on Today with a crisp `1.25.dp` `palette.accent` outline (pulsing softly only when a session is actively running, static under Reduced Motion).
  - Add a quick **150ms staggered-row or smooth alpha morph** (`Animatable`) on day switch + crisp `SquircleShape(4.dp)` cell corners.

---

## 4. Phase 3 `Insights` & `Studio` Consumer Craft Blueprint

Phase 3 replaces the Phase 1/2 skeletons in `InsightsScreen.kt` and `StudioScreen.kt` with the app's two marquee consumer showpieces. Every component below obeys the mathematical contracts in [04-analytics-themes.md](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md) while elevating visual craft to Apple Health / Fitness / Flighty level.

### 4.1 `Insights` Tab — Apple Health / Fitness Caliber Interactive Analytics

#### A. Page Rhythm & Visual Hierarchy (Zero Card-Grid Clutter)
1. **Top Bar + Unified Range Switcher:**
   - Clean screen title `"Insights"` + right-aligned period navigation (`< Oct 12 – 18 >`, plus a compact `"Today"` snap pill when viewing past windows, and a `Share/Export` icon opening our CSV/JSON/`.motbackup` portability sheet).
   - Full-width **`SegmentedPillBar`** (`Day | Week | Month | Year`) with `SpringDetent` sliding indicator.
   - **Horizontal Subject Filter Rail** (compact `LazyRow` of squircle chips: `All Subjects` + each subject with its OKLCH dot; tapping any subject instantaneously cross-fades & re-tints every chart, ring, and heatmap below into that subject's OKLCH ramp!).
2. **Hero Stage — Conical Glow Daily/Period Goal Ring + Rolling KPI Trio:**
   - Left/Center: **`124.dp` `ConicalActivityRing`** showing period completion % (with `> 100%` overlap lap shadow when exceeding goal!) housing a crisp `tnum` percentage inside (`118%`).
   - Beside it: Large **`RollingTabularText`** hero total (`34h 18m`) + directional delta badge vs previous period (`+3h 18m · +10.6%` in calm `palette.positive` container, or `-1h 12m` in neutral `inkSecondary` — **never harsh red guilt!**).
   - Directly beneath (separated by a `0.5.dp` `HairlineDivider`): 3-column typographic KPI strip (`Active Days`, `Daily Avg`, `Deep >=25m`) using `VerticalHairlineDivider` and rolling numbers on range switch.
3. **Interactive Primary Trend Chart (Bespoke 120Hz `drawWithCache` Canvas):**
   - **Day view:** Compact 24h mini focus ribbon (tap to jump straight to `Timeline` tab on that day!) + Subject Breakdown.
   - **Week / Month / Year view:** **Apple-Health-Style Stacked Subject Column Chart** with:
     - G2 squircle rounded top caps (`6.dp` top corners, `1.5.dp` inner stack gaps so adjacent subject colors stay razor crisp).
     - Subtle dashed horizontal `Daily Goal` reference line with right-aligned `tnum` pill (`4h goal`).
     - **120Hz Magnetic Scrubbing:**
       - `8.dp` directional slop disambiguation (`|Δy| > 1.25|Δx|` yields immediately to `LazyColumn`; horizontal drag or `110 ms` hold engages scrub lock with `haptic.scrubTick()`).
       - Active column illuminates at `100%` alpha with subtle specular outline; non-selected columns smoothly dim to `34%` alpha (`drawBehind` alpha multiplier — zero recomposition!).
       - **Floating Frosted Inspection Pill (`FrostedSurface`, `<= 20.dp` blur, `SquircleShape(16.dp)`):** Floats cleanly above the plot area (never occluded by thumb!), tracks `scrubX` horizontally with a critically damped spring (`dampingRatio = 1.0f, stiffness = 950f`), clamped inside chart bounds, showing exact date (`Wed, Oct 14`), `tnum` total (`6h 12m`), and top 2 subject dots!
       - Fires `haptic.scrubTick(emphasis = bucketMs >= dailyGoalMs)` when crossing a goal-hit day!
     - **Animated Range Morphing:** Switching `Week ↔ Month ↔ Year` or tapping a Subject Filter animates bar heights smoothly via `Animatable` (`spring(dampingRatio = 1.0f, stiffness = 400f)`).
4. **Rolling 7d / 30d Momentum & Consistency Card (v1.0 Core Stats):**
   - Single cohesive Level-1 `palette.raised` squircle container (`StudyTrackerThemeTokens.shapes.card`, `0.5.dp` hairline):
   - **Dual-Layer Momentum Canvas:** Muted daily background bars (`22%` alpha) + smooth **Cubic Hermite / Catmull-Rom `SMA_7` curve** (`2.25.dp`, `palette.accent`) + crisp dashed **`SMA_30` baseline** (`1.25.dp`, `inkTertiary`) + subtle soft gradient fill between `SMA_7` and `SMA_30` (`positive @ 14%` when accelerating above baseline, `warning @ 12%` when dipping below).
   - Supports the exact same 120Hz horizontal scrub cursor + `FrostedSurface` floating pill showing `SMA 7d: 5h 14m · SMA 30d: 4h 38m (1.13×)`.
   - Footer strip: **Consistency Rate (`CR_30`, excluding Rest Days!)**, **Active Streak**, and **Goal Streak** in crisp `tnum` badges.
5. **Focus Quality & Fragmentation Strip (Deterministic 2×2 / 2×3 Editorial Bento):**
   - Clean hairline-divided grid inside a single squircle card (zero nested cards!):
     - `Median Block` (`38m`, `tnum`)
     - `Longest Uninterrupted` (`1h 24m`)
     - `Deep Work >= 25m` (`78%` with tiny inline progress bar)
     - `Deep Work >= 45m` (`51%`)
     - `Pause Rate` (`1.1 /hr`, guarded with `"—"` when `< 15m` total)
     - `Micro <10m Leak` (`6%`)
6. **53-Week Contribution Calendar Heatmap (High-Craft Canvas):**
   - Horizontally scrollable 53×7 matrix (`12.dp` G2 squircle cells, `3.dp` gaps) snapped to the current week on open, with sticky weekday rail (`M · W · F`) and crisp month headers above.
   - 5-tier perceptual OKLCH color ramp derived from `palette.accent` (or active filtered subject's OKLCH slot!). Days hitting `>= 125%` of daily goal receive a whisper-thin `0.75.dp` luminous inner rim. Planned/marked Rest Days render with a calm subtle dot/ring so rest never looks like a "missed zero."
   - Tap or `120 ms` press-hold 2D finger glide across cells highlights the hovered square with a `1.5.dp` `inkPrimary` border, fires `haptic.scrubTick()`, and updates a pinned top inspection bar (`Oct 14, 2026 · 5h 42m · 4 sessions`) with 1-tap `"View Day"` jump to Timeline!
7. **D-Day Daily Pacing Card (When Active D-Day Exists):**
   - Elevated squircle card featuring countdown badge (`D-42`), title (`Bar Exam`), progress bar (`382 / 600h · 64%`), and two crystal-clear deterministic pacing pills: `Need 5.2h/day` vs `14d Pace 4.8h/day` (`-0.4h/day`), plus projected completion date (`Est. May 22 · 4d late` or `Est. May 14 · 4d ahead`).
8. **Subject Breakdown Ledger with Micro-Rings:**
   - Sorted list with Hamilton exact-100% percentages, `24.dp` per-subject `ConicalActivityRing` (when a subject has a daily/weekly goal), proportional bar, and delta vs trailing 7d average.

---

### 4.2 `Studio` Tab — 42% Live-Preview Tactile Theme Studio

Transforms `StudioScreen.kt` from a flat settings list into an Apple-Watch-Face-Studio-caliber live creative sanctuary (aligned with [04-analytics-themes.md §2.4](file:///d:/MyOwnTimer/docs/plan/04-analytics-themes.md#L971-L1002)):

#### A. Split-Viewport Architecture (No Modal Dialogs, 120fps Live Draft)
- **Compact Top Bar (`48.dp`):** Title `"Studio"` on left; when unsaved edits exist on a custom draft, smoothly reveals `[Undo] [Redo] [Save]` pills (30-step `ArrayDeque<ThemeSpecV1>` history) with `AnimatedVisibility` + `SpringSettle`.
- **Top ~42% Viewport — Live Interactive Preview Stage (`HorizontalPager` with 3 Miniature Live Screens):**
  - Renders **real, scaled live Compose previews** (not fake static PNGs!) bound directly to `draftThemeSpec: StateFlow<ThemeSpecV1>` via nested `StudyTrackerTheme(paletteOverride = compiledDraftPalette, ...)` so every slider tick updates the preview at 120fps!
  - **3 Swipeable Miniature Pages** (framed inside subtle device-bezel G2 squircle cards with `0.5.dp` specular rim and pagination dots below):
    1. **Today Miniature:** Shows date header, live rolling Hero Clock + `ConicalActivityRing`, `SegmentedPillBar`, 3 sample OKLCH subject rows, and mini floating `FrostedSurface` Capsule + Dock!
    2. **Focus Miniature:** Shows the active `TimerFaceId` (`Swiss Minimalist`, `Chronometer Ring`, or `Calm OLED Dim` with Night Amber & Dim Luminance applied live!) so users immediately see how their clock looks on their desk.
    3. **Insights Miniature:** Shows a miniature stacked bar chart + 5-tier heatmap strip + D-Day badge — proving instantly whether their custom palette & subject colors stay crystal-clear on analytics charts!
  - **Press-and-Hold "Compare Original":** Holding anywhere on the Preview Stage swaps the preview cleanly back to the persisted theme with a floating frosted `"ORIGINAL"` pill and a crisp `haptic.subtleTap()`; releasing snaps back to the draft!
- **Bottom ~58% Viewport — Canonical 5-Tab Tactile Control Deck:**
  - Pinned **`SegmentedPillBar`** / compact scrollable pill tabs: `Presets | Surfaces | Colors | Type | Clock`.
  - **`Presets` Tab:**
    - 2-column visual gallery of the **6 Curated Starter Themes** (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*) + user's Saved Custom Themes. Each card renders a crisp miniature visual swatch (ground + raised surface + hairline + accent pill + 4 OKLCH subject dots) inside a G2 squircle with a glowing active border!
    - **Share & Import Action Strip:** Clean 1-tap pills for `Copy MOT1: Code`, `Paste MOT1: Code`, `Export .mottheme.json`, and `Import Theme` (opening a live preview confirmation before applying; strict 32 KB sandboxed validator).
  - **`Surfaces` Tab:**
    - `Appearance` (`System | Dark | Light`) via `SegmentedPillBar`.
    - `OLED True Black` toggle (`#000000` canvas with hairline elevation shift).
    - `Glass Blur` (`0..20.dp` hard ceiling) via **`TactilePillSlider`** (live-blurring the preview stage's miniature Capsule & Dock!).
    - `Corner Profile` (`Sharp | Balanced | Soft`) + `Continuous Squircles` toggle + `Density` (`Compact | Comfortable | Spacious`).
    - `Reduce Transparency` & `Tactile Haptics` (`Crisp | Subtle | Off`) switches.
  - **`Colors` Tab:**
    - `Material You Dynamic Color` selector (`Off | Accent Only | Full Tonal`).
    - Curated **Accent Swatch Grid** + fine OKLCH Hue/Chroma/Lightness **`TactilePillSlider`** tuners.
    - **12-Slot Subject Harmony Strip** previewing all 12 WCAG-resolved OKLCH subject slots side-by-side on the draft's actual `raised` surface.
    - **Live WCAG 2.1 AA Contrast Guard Badge:** Displays real-time exact contrast ratio (e.g., `✓ 12.8:1 AAA` in `positive`, or `⚠ 3.4:1 Low Contrast` in `warning`) with a 1-tap **`Auto-Fix Legibility`** pill that runs our OKLCH lightness binary-search solver (`>= 4.5:1`) without altering the user's hue!
  - **`Type` Tab:**
    - Visual preview cards for the 4 Typography Pairings (`System Refined`, `Swiss Grotesk`, `Editorial Serif`, `Horology Mono`) showing a live sample `04:32:18` specimen + `Timer Weight` (`Light | Regular | Medium`) + `Slashed Zero` toggle.
  - **`Clock` Tab:**
    - Visual selector cards for the v1.0 Timer Faces (`Swiss Minimalist`, `Chronometer Ring`, `Calm OLED Dim`) showing miniature live clock renderings!
    - Inline toggles for `Dim Trailing Seconds`, `Calm OLED Auto-Dim` (`Off | 30s | 60s | 2m`), `Dim Luminance` (`TactilePillSlider`), `Night Amber Tint`, and `Hide Seconds in Dim Mode`.

---

## 5. Phased Execution Checklist for Wave 3B & 3C Engineers

1. **Wave 3B — `:core:designsystem` Foundation & Dependencies:**
   - Add `com.stoyanvuchev:squircle-shape:5.5.0` (`:core:designsystem`) and `sh.calvin.reorderable:reorderable:3.1.0` (`:app`) to `gradle/libs.versions.toml` and verify clean compile + R8 release shrink.
   - Implement `StudyTrackerShapes` (G2 squircles + `CornerProfile`), `RollingTabularText` (per-char spring odometer + dimmed `:SS`), API 33+ AGSL specular rim/grain inside `FrostedSurface` (w/ API 31–32 fallback), `ConicalActivityRing` (>100% overlap shadow), `TactileRulerPicker`, `TactileWheelTimePicker`, `TactilePillSlider`, and `HoldToConfirmButton`.
2. **Wave 3C-1 — Existing Screen Polish Pass (Hits #1–#10):**
   - Upgrade `MainShell.kt` (`FloatingBottomNavBar` draw-phase sliding spring glass pill + G2 squircle), `TodayScreen.kt` (live rolling hero + compact `ConicalActivityRing` + live segmented bar + inset squircle groups + empty-state motifs), `LivingChronometerCapsule.kt` (hold-to-stop + leading subject glow + grabber + bottom hairline progress), `FocusModeScreen.kt` (ambient aura + rolling hero + conical `ChronometerRingCanvas` + hold-to-stop + quick face switcher), `TimerSettingsSheet.kt` (`TactileRulerPicker` + `TactilePillSlider`), `SessionEditorSheet.kt` (inline `TactileWheelTimePicker` + visual pause-cutout split scrubber), `SubjectManagerSheet.kt` (`reorderable:3.1.0` spring displacement), and `TimelineScreen.kt` / `ContinuousTimelineCanvas.kt` / `TenMinuteGridView.kt` (smart auto-scroll, porcelain blocks, vertical scrub loupe, live 10m cell pulse).
3. **Wave 3C-2 — Phase 3 `Insights` & `Studio` Delivery:**
   - Build full `InsightsScreen` (Section 4.1) backed by `< 50 ms` deterministic SQLite rollups and zero-recomposition 120Hz Canvas charts.
   - Build full 42% live-preview `StudioScreen` (Section 4.2) backed by `ThemeSpecV1`, 30-step undo/redo, live WCAG AA solver, and `.mottheme.json` / `MOT1:` sharing.
