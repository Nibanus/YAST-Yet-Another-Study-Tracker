# Design System, UX Architecture & Motion Specification — Nibanus's Study Tracker

> **App Identity (Locked):** `Nibanus's Study Tracker` (`com.nibanus.studytracker`) — 100% Free / Personal / Open-Source  
> **Document Owner:** UI/UX & Motion Designer (`ux-designer`)  
> **Target Platform (Locked):** Native Android (`minSdk = 31` / Android 12+ baseline, `compileSdk = targetSdk = 36` / Android 16; verified on physical 120Hz OLED Android hardware; Jetpack Compose + Material 3 + Jetpack Glance)  
> **Default Day Reset (Locked):** `00:00` midnight (`day_reset_minutes = 0`, configurable `00:00–06:00` in 30m steps)  
> **Surface Mode:** **Operate** — high-frequency daily working instrument where speed, legibility, spatial predictability, and tactile craft take precedence over visual ornament.  
> **Core Mandate:** Combine YPT's study-tracking depth, customizability, and visual telemetry with Apple-caliber physicality, interruptible spring motion, and restraint — translated authentically into Android's native interaction grammar with **zero AI bloat and zero lag**.

---

## 1. Design Philosophy & Platform Discipline

### 1.1 Authentic Android, Apple-Caliber Physicality
This app is **not an iOS skin** on Android. Importing Cupertino switches, edge-swipe back chevrons, or iOS action sheets fails Android's familiarity test and breaks muscle memory for fluent Android users. Instead, we separate **universal physical craft** from **platform idiom**:

| Layer | What We Carry from Apple's Fluid Interfaces | How It Expresses Authentically on Android |
|---|---|---|
| **Responsiveness** | Zero-latency press acknowledgment on pointer-down; continuous 1:1 manipulation during gestures. | Immediate visual compression on `PressInteraction.Press` (`ACTION_DOWN`) + `graphicsLayer` updates bypassing Composition/Layout. |
| **Physics & Continuity** | Interruptible springs seeded with release velocity, exponential momentum projection, rubber-banding boundaries, symmetric enter/exit paths. | Compose `Animatable` + `SpringSpec`, `SharedTransitionLayout` container morphs, and **Predictive Back** driving continuous dismissal. |
| **Typography Craft** | Optical sizing, size-specific tracking & leading, strict tabular numerals (`tnum`) for live metrics. | Material 3 role scale in `sp` units (honoring system font scaling up to `1.5×`), Roboto Flex / custom variable fonts, native `fontFeatureSettings`. |
| **Material Depth** | Subtle directional edge lighting, disciplined blur/translucency for floating chrome, dimming scrims only for modal focus. | Material 3 tonal surface elevation, `Dp.Hairline` specular strokes, native `RenderEffect` blur (baseline on `minSdk = 31`) with Reduce Transparency & Power Save fallbacks. |
| **Navigation & Controls** | Direct, specific labels; progressive disclosure; one primary action per focal surface. | Material 3 Navigation Bar (compact) → Navigation Rail / Permanent Drawer (`WindowSizeClass`), Material Symbols, Material switches/chips/sheets/snackbars, Glance widgets, Android Ongoing Chronometer Notification. |
| **Multimodal Feedback** | **Causality**, **Harmony** (same-frame visual + haptic), and **Utility** (restraint). | Native `VibratorManager` & `VibrationEffect.Composition` primitives (baseline on `minSdk = 31`) with motor-capability `HapticFeedbackConstants` fallbacks. |

### 1.2 The Eight Working Principles (Applied to Study Workflows)
1. **Purpose & Zero-Bloat Restraint:** Every element must serve timing, planning, deterministic reflection, or visual craft. Zero AI coaches, chatbots, invasive app-blocking permissions, motivational popups, streak guilt-tripping modals, or ad banners.
2. **Agency & Forgiveness:** Starting/switching timers never pops a confirmation dialog. Mistakes are reversible via immediate **Undo Snackbars** (e.g., `"Switched to Physics · Undo"`, `"Session discarded · Undo"`). Confirmation dialogs are strictly reserved for destructive, irreversible actions (deleting a subject with historical logs, resetting database).
3. **Zero-Latency Directness:** Cold-start to ticking timer takes **<1 second and 1 tap**. No splash-screen choreography, no login gate, no blocking network calls.
4. **Spatial Continuity:** Nothing teleports. The persistent Active-Timer Capsule physically expands into Active Focus Mode and folds back into the exact capsule on drag-down or Predictive Back.
5. **Simplicity Over Minimalism:** Do not hide critical controls behind unlabeled icons or mystery gestures. Common path (`Start`, `Pause`, `Switch Subject`) is 1 tap; secondary configuration (Pomodoro cadence, sub-topics, custom day-reset) sits one level deeper in contextual sheets.
6. **Hardware Respect:** Design for 6+ hour continuous study sessions on 120Hz OLED phones: prevent OLED black-smear while scrolling, prevent OLED burn-in during desk-clock Focus Mode, and eliminate CPU wakeups when screen is off or in Ongoing Notification.
7. **Deterministic Honesty:** Every number, chart, forecast, and contrast indicator is computed deterministically from local records. Empty or low-data states state exact facts honestly.
8. **Earned Delight:** Delight comes from a capsule catching the thumb's velocity mid-flick, a chart crosshair ticking subtly against each day bar, and a burn-in-safe desk clock glowing gently at 2:00 AM — never confetti cannons or decorative lottie loops.

### 1.3 The Signature Move
In Operate mode, standard platform chrome handles structure while **one concrete signature interaction** anchors product identity:

> **The Living Chronometer Capsule:** Whenever a study session is active (running or paused), a machined, tactile pill capsule floats cleanly `10dp` above the bottom Navigation Bar (or docked in the Navigation Rail on tablets). It ticks continuously in tabular numerals, glows faintly with the active subject's semantic dot, accepts a 1-tap Play/Pause directly on its trailing button, and **morphs seamlessly via shared-bounds physics** into the full-screen **Active Focus Mode** when tapped or dragged upward — and folds right back when dragged down or dismissed via Predictive Back, without a single frame of digit flicker.

### 1.4 Hard Craft-Floor Bans (Non-Negotiable)
Engineers and designers must reject any PR introducing the following:
- **Zero AI Surfaces:** No AI tips, AI study summaries, AI theme generators, or sparkle icons (`✨`).
- **No Eyebrows / Kickers Above Headings:** Let the heading itself establish hierarchy; never prepend tiny uppercase decorative category labels above screen titles.
- **No Nested Cards or Boilerplate Metric-Card Grids:** Avoid stacking rounded cards inside rounded cards or laying out identical icon+number+label boxes everywhere. Use tonal grouping, clean typography hierarchy, and inset hairline dividers.
- **No One-Sided Accent Stripes on Rounded Boxes:** Never put a 4dp vertical colored bar down the left edge of a rounded row. Identify subjects via a crisp circular color dot/ring (`10–12dp`) or a softly tinted circular play control.
- **No Gradient Text or Zero-Offset Neon Glows:** Emphasis comes from weight, scale, and luminance contrast.
- **No Decorative Blur Inside Scrolling Lists or Modal Sheets:** Frosted `RenderEffect` blur is strictly capped (`<= 20.dp`) to **3 bounded floating chrome surfaces** (Living Chronometer Capsule, Bottom Nav Bar / Rail Dock, Floating Chart Inspection Tooltip).
- **No Emoji as System Icons:** All icons come from a single unified vector set (**Material Symbols Rounded**, weight `400` default / `500` active, `24dp` optical size) — user-chosen subject badges may optionally allow custom monochrome icons from a curated vector library rather than mixed platform emojis.
- **No Unnecessary Modals:** Prefer inline edits, non-blocking bottom sheets, and Undo Snackbars over blocking dialogs.

---

## 2. Visual Foundations

### 2.1 Typography Scale & Mandatory Tabular Numerals (`tnum`)

**Font Stack Strategy:**
- **Primary UI & Body Family:** Android system variable font (`Roboto Flex` on API 34+, `Roboto` fallback) by default for instantaneous load and native optical sizing (`opsz`). Theme Studio supports switching UI/Clock pairings cleanly (e.g., *Swiss Sans / Inter Variable*, *Editorial Tabular*, *Precision Mono* for clock faces only — never display fonts in buttons or nav labels).
- **Scale Discipline:** All font sizes strictly use **`sp`** (never `dp` or `px`) and are audited at Android `font_scale = 1.0`, `1.3`, and `1.5`. Tight Operate-mode step ratio (`~1.15–1.20×`) keeps dense telemetry scannable.
- **Optical Tracking & Leading Rule:** Never apply one global letter-spacing. Large numerals/headlines use negative tracking (floored at `-0.03em`, never tighter than `-0.04em`); body sits at `0em`; small micro-labels (`11–12sp`) receive positive tracking (`+0.02em` to `+0.04em`) for crisp legibility.
- **Mandatory `tnum` Contract:** **Every** ticking timer, elapsed readout, countdown, D-Day counter, table cell, chart axis label, and duration pill MUST set `fontFeatureSettings = "tnum, lnum"` so changing digits (`1` → `8`) never cause horizontal layout jitter at 1Hz or 10Hz.

| Role Token | Usage | Size (`sp`) | Line Height (`sp`) | Weight | Tracking (`em`) | Font Features |
|---|---|---:|---:|---|---:|---|
| `TimerDeskHero` | Focus Mode Landscape / Desk Clock | `84–96` *(auto-fit)* | `88–100` | `300`–`500` | `-0.030` | `"tnum, lnum"` |
| `TimerFocusHero` | Active Focus Mode Portrait Clock | `60` | `64` | `400`–`500` | `-0.025` | `"tnum, lnum"` |
| `TimerTodayTotal` | Today Home Daily Cumulative Total | `40` | `44` | `500` | `-0.020` | `"tnum, lnum"` |
| `MetricPrimary` | Insights Headline KPIs (`34h 18m`) | `28` | `32` | `600` | `-0.015` | `"tnum, lnum"` |
| `HeadlineScreen` | Top App Bar Screen Title (`Today`, `Insights`) | `24` | `30` | `600` | `-0.015` | default |
| `TitleSection` | Section Headers inside Scroll Views | `17` | `22` | `600` | `-0.008` | default |
| `TitleRow` | Subject Names, Sheet Headers, Task Titles | `16` | `22` | `500` | `-0.004` | default |
| `TimerRowCompact` | Subject Row Duration, Active Capsule Clock | `16` | `20` | `500` | `0.000` | `"tnum, lnum"` |
| `BodyPrimary` | Descriptions, Session Notes, Settings Copy | `15` | `22` | `400` | `0.000` | default |
| `BodySecondary` | Metadata, Timestamps, Sub-topic Labels | `13` | `18` | `400` | `+0.005` | `"tnum"` when numeric |
| `LabelControl` | Buttons, Tabs, Segmented Controls, Chips | `14` | `18` | `500` | `+0.005` | default |
| `LabelNav` | Bottom Nav Bar / Rail Labels | `12` | `16` | `500` | `+0.015` | default |
| `CaptionData` | Chart Axes, Heatmap Days, Micro Badges | `11` | `14` | `500` | `+0.025` | `"tnum, lnum"` |

**Font-Scale (`1.3×–1.5×`) Overflow Rules:**
- Timer hero clocks cap dynamic scaling (`coerceAtMost(1.15f)` for `TimerFocusHero` and `TimerDeskHero` only, where glyphs are already ≥60sp) so `HH:MM:SS` never wraps onto two lines.
- Subject rows transition smoothly from horizontal `Name + Duration` to stacked vertical layout if width drops below comfortable measure at `1.5×` font scale.
- Segmented tabs and nav labels use `maxLines = 1` with `TextOverflow.Ellipsis` and full TalkBack content descriptions.

---

### 2.2 Layered Surface Hierarchy & Semantic Color System

Every UI surface references **semantic role tokens** — raw hex literals are prohibited in UI components so Theme Studio presets, Material You Dynamic Color, and Light/Dark switches compose without contrast regressions.

#### Hardware Note: Solving OLED Black-Smear vs True-Black Efficiency
On high-refresh OLED displays at low night-study brightness, scrolling `#12141A` cards over `#000000` causes visible purple/black pixel wake smear because pixels take several milliseconds to transition out of full off-state. Therefore:
- **Default Dark Scrolling Ground (*Obsidian Studio*, `oledTrueBlack: false`):** `#090A0D` (maps to `ThemeSpecV1.canvas` in `04-analytics-themes.md`) — virtually indistinguishable from black in dark rooms while keeping OLED sub-pixels pre-biased to eliminate 120Hz scroll smear.
- **True OLED Black (`#000000`):** Used **by default** in static **Active Focus Mode** and **OLED Dim Mode**, and exposed as an explicit **"Pure OLED Black Everywhere"** (`oledTrueBlack: true`) toggle inside Theme Studio for users who prefer pixel-off backgrounds app-wide.

#### Canonical Semantic Palette Tokens

| Semantic Token | Dark: *Obsidian Studio* *(Default)* | Dark: Pure OLED Toggle | Light: *Alabaster Paper* | Contrast & Usage Rule |
|---|---|---|---|---|
| `surfaceGround` | `#090A0D` | `#000000` | `#F5F6F8` | Root viewport background (edge-to-edge behind system bars) |
| `surfaceLevel1` | `#12141A` | `#0C0E12` | `#FFFFFF` | Primary grouped containers, subject list surface, telemetry panels |
| `surfaceLevel2` | `#1A1D26` | `#151820` | `#EBEEF3` | Floating Active-Timer Capsule, recessed tracks, bottom sheets |
| `surfaceLevel3` | `#232734` | `#1E222D` | `#FFFFFF` *(+shadow)* | Floating chart scrub tooltips, popovers, dialogs |
| `inkPrimary` | `#F3F5F8` | `#F3F5F8` | `#111318` | Primary text & active timers (avoids pure `#FFF` OLED halation; **≥15:1**) |
| `inkSecondary` | `#99A2B3` | `#99A2B3` | `#525B6C` | Secondary labels, timestamps, inactive nav icons (**≥6.4:1**) |
| `inkTertiary` | `#6E778A` | `#6E778A` | `#6E7787` | Placeholders, disabled labels, chart axis ticks (**≥4.5:1** on `surfaceGround`) |
| `borderHairline` | `rgba(255,255,255,0.08)` | `rgba(255,255,255,0.12)` | `rgba(17,19,24,0.08)` | `0.5.dp` (`Dp.Hairline`) structural edges & inset list separators |
| `borderSpecular` | `rgba(255,255,255,0.15)` | `rgba(255,255,255,0.18)` | `rgba(255,255,255,0.85)` | Top-edge `0.5.dp` highlight on floating glass chrome & sheets |
| `accentPrimary` | `#5E9EFF` *(Themeable)* | `#5E9EFF` | `#2563EB` | Primary interactive action, active selection, focus highlight (**≥4.5:1** text) |
| `accentContainer` | `rgba(94,158,255,0.16)` | `rgba(94,158,255,0.18)` | `rgba(37,99,235,0.10)` | Tonal buttons, active segmented pill, active subject row tint |
| `stateActive` | `#34D399` | `#34D399` | `#059669` | Running timer live dot, goal met, positive trend delta |
| `statePaused` | `#FBBF24` | `#FBBF24` | `#D97706` | Paused session capsule, low-contrast warning, behind-pace indicator |
| `stateDestructive` | `#F87171` | `#F87171` | `#DC2626` | Delete/discard confirmation, validation/import error |
| `scrimModal` | `rgba(0,0,0,0.62)` | `rgba(0,0,0,0.72)` | `rgba(17,19,24,0.38)` | Modal sheet & dialog backdrop dimming |

#### Subject Color Harmony System (12 Curated OKLCH Slots)
To keep the 24h timeline, pie/bar breakdowns, and subject list visually calm rather than rainbow-cluttered, subject colors use **dual-mode perceptually uniform OKLCH pairs**:
- **Dark Mode Subject Swatches:** Lightness `L ≈ 0.72–0.76`, Chroma `C ≈ 0.13–0.15` (luminous and distinct on `#090A0D` without neon eye-strain): *Cobalt `#6BA3FF`*, *Emerald `#4FD1A5`*, *Amber `#F4B860`*, *Coral `#F28482`*, *Violet `#A992FA`*, *Teal `#56C2D6`*, *Rose `#E88BB5`*, *Sage `#92C97D`*, *Terracotta `#E69B75`*, *Indigo `#8393F5`*, *Ochre `#D9C066`*, *Slate `#94A3B8`*.
- **Light Mode Subject Swatches:** Lightness `L ≈ 0.50–0.56`, Chroma `C ≈ 0.15–0.17` so text/icons tinted with the subject hue maintain **≥4.5:1** contrast on `#FFFFFF`.
- **Material You Dynamic Color (Baseline on `minSdk = 31`, Opt-In):** Maps `dynamicDarkColorScheme` / `dynamicLightColorScheme` onto `surfaceGround`, `surfaceLevel1–3`, `accentPrimary`, and `accentContainer` while keeping subject hues independent so user subject color-coding never breaks when changing phone wallpapers.

---

### 2.3 Elevation Ladder & Hairline Lighting

Depth is expressed through **tonal stepping + `0.5.dp` machined hairline borders + restrained soft ambient shadow** — never thick muddy drop shadows or flat gray boxes.

| Elevation Tier | Components | Surface Fill | Border Treatment | Shadow |
|---|---|---|---|---|
| **Level 0 (Canvas)** | App root, Focus Mode canvas | `surfaceGround` | None | None |
| **Level 1 (Grouped)** | Subject list panel, Analytics blocks, Settings groups | `surfaceLevel1` | `0.5.dp` `borderHairline` (dark OLED & light) | None (dark) / `1dp` ambient `rgba(17,19,24,0.03)` (light) |
| **Level 2 (Floating Chrome)** | Active-Timer Capsule, Bottom Nav Bar | Translucent `surfaceLevel2` + bounded blur (Tier A) | `0.5.dp` all-around `borderHairline` + top `0.5.dp` `borderSpecular` | `8dp` blur, `4dp` Y-offset, `rgba(0,0,0,0.28)` dark / `rgba(17,19,24,0.08)` light |
| **Level 3 (Sheets)** | Modal & Standard Bottom Sheets | `surfaceLevel2` (dark) / `surfaceLevel1` (light) | Top-edge `0.5.dp` `borderSpecular` | `16dp` blur, `-4dp` Y-offset |
| **Level 4 (Inspection)** | Chart Scrub Tooltip, Context Popovers, Dialogs | `surfaceLevel3` + bounded blur | `0.5.dp` `borderSpecular` | `14dp` blur, `6dp` Y-offset, context-aware heavier over charts |

**Scroll Edge Effects (No Hard Sticky Dividers):**
When scrollable content passes beneath a transparent Top App Bar or floating Bottom Bar, render a `20dp` vertical alpha-gradient fade (`surfaceGround` `92% → 0%`) whose alpha interpolates smoothly from `0f → 1f` across the first `24dp` of scroll (`firstVisibleItemScrollOffset`). When at scroll top (`0dp`), zero seam exists.

---

### 2.4 Tasteful GPU Frosted Materials & Blur Performance Budget

Blurs are the #1 cause of 120Hz frame drops on mid-range Android GPUs when applied carelessly. We enforce a strict **Hardware-Tiered Blur Budget**:

| Tier | Runtime Condition | Visual Recipe | Max Blur Radius |
|---|---|---|---|
| **Tier A: Full GPU Frosted Glass *(Default on `minSdk = 31`)* ** | `ActivityManager.isLowRamDevice == false`, `PowerManager.isPowerSaveMode == false`, Reduce Transparency `OFF`, and Theme blur `> 0%` | Bounded backdrop `RenderEffect.createBlurEffect` (Haze/AGSL backdrop layer) + `1.35×` subtle color saturation boost + `surfaceLevel2` at `72%` alpha (dark) / `78%` alpha (light) + `0.5.dp` `borderSpecular` top edge. | **`20.dp` hard ceiling** (`16–18.dp` typical) |
| **Tier B: Fast Translucent Scrim Fallback** | Low-RAM devices (`isLowRamDevice`), Android **Power Save Mode** (`isPowerSaveMode`), or Theme blur set to `Low / Perf` | Zero GPU blur pass. Smooth translucent `surfaceLevel2` at `90%` alpha (dark) / `93%` alpha (light) + `0.5.dp` specular hairline + soft elevation shadow. | `0.dp` |
| **Tier C: High-Contrast / Reduce Transparency** | System High Contrast enabled, or App `Reduce Transparency` toggle `ON` | `100%` opaque `surfaceLevel2` + `1.dp` high-contrast outline (`inkSecondary` at `45%` alpha). | `0.dp` |

**Strict Blur Placement Rules:**
1. **Allowed ONLY on 3 bounded floating chrome surfaces:** (a) Living Chronometer Capsule (Active-Timer Pill), (b) Bottom Navigation Bar / floating rail dock, (c) Floating Chart Inspection Tooltip. **Modal bottom sheets are explicitly excluded from frosted `RenderEffect` blur** (they render on crisp solid/high-opacity `surfaceLevel2` with a standard dimming scrim).
2. **NEVER stack translucent surfaces:** A sheet opening over the bottom bar uses a solid/high-opacity surface (`96%+`), never translucent glass over translucent glass.
3. **NEVER animate blur radius continuously above `18.dp`:** During Capsule ↔ Focus Mode expansion, cross-fade a pre-bounded glass layer's alpha (`graphicsLayer { alpha }`) instead of re-allocating a new `RenderEffect` every single frame at 120Hz!
4. **Vibrancy Over Wallpaper / Blur:** When a user applies a custom background wallpaper in Theme Studio, foreground text never sits raw over the photo — an adaptive luminance analyzer computes median luminance and enforces a dynamic scrim (`35%–72%` tinted black/white) guaranteeing `≥4.5:1` WCAG AA contrast on all labels.

---

## 3. Navigation & Spatial Architecture

### 3.1 Top-Level Navigation & Adaptive WindowSizeClasses

Four direct, specific destinations cover 100% of daily workflows without burying essential tools under a "More" junk drawer:

| # | Destination Label | Icon (Material Symbols Rounded) | Core Job | Primary Quick Action |
|---|---|---|---|---|
| 1 | **`Today`** | `timer` / `play_circle` | Start/switch timers in 1 tap, monitor daily total & D-Day, check today's tasks. | Tap any subject's Play button (no redundant FAB needed; `+` in top bar adds subject). |
| 2 | **`Timeline`** | `view_timeline` / `calendar_today` | Review 24h color-coded study blocks (with custom day-reset hour), manage todos, edit/log sessions. | Contextual compact FAB: **`+ Log`** (logs manual session or adds todo based on active sub-view). |
| 3 | **`Insights`** | `bar_chart` / `monitoring` | Deterministic analytics: Day/Week/Month/Year charts, Focus Quality, Rolling 7d/30d Momentum, D-Day daily pace (`v1.0`); `24×7` Circadian Matrix, 7-bin Histogram & D-Day Burn-Up (`v1.5`). | Period switcher & Subject filter chip. |
| 4 | **`Studio`** | `palette` / `tune` | Live Theme Studio, Timer preferences (day-reset hour, Pomodoro presets, OLED dim), Open Data Export/Backup. | Instant live theme preview + 1-tap preset apply. |

#### Responsive Layout Adaptation (`WindowSizeClass` — Never Stretch Phone UI!)
- **Compact (`width < 600dp`, Portrait Phones & Multi-Window Narrow):**
  - Material 3 Navigation Bar (`64dp` height + `navigationBarsPadding()`), 4 items with active pill indicator (`64×32dp` `accentContainer`).
  - Persistent Active-Timer Capsule floats centered `10dp` above the Navigation Bar.
- **Medium (`600dp <= width < 840dp`, Landscape Phones, Unfolded Foldables, Portrait Tablets):**
  - Material 3 **Navigation Rail** (`80dp` wide on start edge, respecting `displayCutout` & `statusBars` insets).
  - Persistent Active-Timer Capsule docks bottom-center (`maxWidth = 380dp`, `16dp` bottom margin above `navigationBarsPadding()`).
  - Foldable **Tabletop / Half-Opened Posture** (`FoldingFeature.State.HALF_OPENED` horizontal hinge): Active Focus Mode automatically places the Giant Chronometer on the **top half** and Touch Controls / Current Task on the **bottom half**, turning the phone into a native desk stand!
- **Expanded (`width >= 840dp`, Landscape Tablets & Desktop Mode):**
  - Material 3 Navigation Rail or Compact Permanent Drawer (`240dp`) + **Two-Pane Master-Detail Layouts**:
    - `Today`: Left pane (`45%`) Daily Total + Subject Timer List; Right pane (`55%`) Live 24h Today Timeline & Todos.
    - `Insights`: Left pane (`40%`) Period KPIs + Subject Breakdown; Right pane (`60%`) Full-width Interactive Canvas Charts & Circadian Matrix.
    - `Studio`: Left pane (`45%`) Sticky Full-Height Interactive Live Preview (Today / Focus / Insights tabs); Right pane (`55%`) Scrollable Token Controls.

### 3.2 Complete Gesture Map & System Interoperability

Every gesture respects Android's **24dp horizontal system edge-back exclusion zone** so app gestures never collide with OS Predictive Back. Touch hysteresis threshold is **`8dp`** before committing a drag axis, and horizontal vs. vertical intent locks cleanly on first commitment (`abs(dx) > abs(dy) * 1.25f`).

| Surface / Element | Gesture | Immediate Feedback (Track Phase) | Commit Action (Release Phase) | Conflict / Safety Rule |
|---|---|---|---|---|
| **Any Screen** | **System Edge-Back (Predictive Back)** | Native Compose `PredictiveBackHandler` drives continuous scale/translation preview (`0.0 → 1.0`). | Focus Mode collapses smoothly to Capsule; Sheets dismiss; Sub-screens pop. | Never hijacked. Users can always collapse Focus Mode cleanly to the Capsule or exit screens predictably. |
| **Subject Row Play Button** | **Tap** | Immediate scale `1.0 → 0.93` on `ACTION_DOWN` + subtle highlight. | Starts subject timer (or switches seamlessly from running subject) on `ACTION_UP`; cancel by dragging finger >`16dp` outside hit target. | `48×48dp` minimum hit box (`8dp` min spacing from adjacent controls). |
| **Subject Row Body** | **Tap** | Gentle tonal ripple (`accentContainer` at 8%). | Opens non-blocking Subject Detail & Sub-topic Bottom Sheet. | Does not accidentally start timer (clear spatial separation from Play button). |
| **Subject Row Handle** | **Long-Press (300ms) + Vertical Drag** | Row lifts (`scale 1.02`, `Level 3` shadow) + `DRAG_START` haptic; tracks finger 1:1. | Reorders subjects cleanly with spring swaps (`LOW_TICK` per slot crossed). | Only vertical axis active; auto-scrolls list near edges. |
| **Active-Timer Capsule** | **Tap Body** | Subtle press scale (`0.98`). | Shared-bounds spring morph into Full-Screen Focus Mode. | Trailing Play/Pause button consumes its own tap independently. |
| **Active-Timer Capsule** | **Vertical Drag Up** | 1:1 vertical tracking + live container width/radius/backdrop scrim interpolation (`progress = 0f..1f`). | Commits to Focus Mode if `projectedEnd > 35%` or upward flick velocity `> 900 dp/s`; else springs back cleanly. | Fully interruptible mid-flight. |
| **Active-Timer Capsule (Paused ONLY)** | **Vertical Drag Down** | Tracks downward with slight alpha fade + rubber-band resistance. | Saves & closes paused session (or discards if `< 15s`, configurable default matching `01`) with **Undo Snackbar**. | **Running** capsule rubber-bands downward and refuses dismissal to prevent accidental session loss! |
| **Active Focus Mode** | **Vertical Drag Down (anywhere outside buttons)** | 1:1 container shrink + corner-radius round-in (`0dp → 28dp`) revealing dimmed underlying screen at `scale 0.94 → 1.0`. | Collapses smoothly into Active-Timer Capsule with velocity handoff. | In OLED Dim Mode, single tap wakes luminance first; swipe-down works once awake. |
| **Focus Mode Stop Button** | **Hold (`600ms`)** *(configurable; 1-tap if `<15s`)* | **Linear** circular progress ring fills around button + progressive micro-ticks. | Ends & commits study session with decisive `THUD + CLICK` haptic. | Early release cancels rapidly via `SpringSnappy` (`140ms`). |
| **24h Timeline** | **Pinch-to-Zoom (Vertical)** | Continuous hour-row height scaling (`36dp/hr` compact → `120dp/hr` granular 15m grid). | Settles smoothly to nearest readable density anchor without losing focal hour under fingers. | Single-finger vertical drag remains native scroll. |
| **Analytics Canvas Charts** | **Press & Horizontal Scrub** | Vertical hairline crosshair locks 1:1 to finger X; top-pinned inspection tooltip updates live; `LOW_TICK` on each data bucket boundary. | Lifts crosshair gently (`180ms` fade) on finger-up, or stays pinned if user tapped a single bar directly. | `touch-action` locks horizontal once scrub threshold (`8dp`) triggers so parent vertical scroll pauses cleanly. |
| **Bottom Sheets** | **Vertical Drag** | 1:1 `graphicsLayer { translationY }` tracking; scrim alpha linked strictly to sheet progress. | Projects momentum (`decel = 0.998`) to nearest snap detent (`92%`, `48%`, `0% Dismiss`). | Nested `LazyColumn` only hands drag to sheet when scrolled to exact top (`index == 0 && offset == 0`). |

---

### 3.3 Signature Interaction: Persistent Active-Timer Capsule ↔ Active Focus Mode

The Active-Timer Capsule is rendered in a root-level overlay inside Compose's `SharedTransitionLayout` so it persists seamlessly across all 4 top-level tabs (`Today`, `Timeline`, `Insights`, `Studio`) without ever unmounting or resetting its chronometer state.

```
┌─────────────────────────────────────────────────────────┐
│  [Underlying Active Tab Screen — e.g. Today / Insights] │
│                                                         │
│                                                         │
│   ╭─────────────────────────────────────────────────╮   │  ← Capsule floats 10dp above NavBar
│   │ ●  Organic Chemistry      01:24:09    [ ⏸ ]    │   │    Height: 56dp | Radius: 28dp (Pill)
│   ╰─────────────────────────────────────────────────╯   │    Surface: Tier A Frosted Level 2
├─────────────────────────────────────────────────────────┤
│   [Today]       [Timeline]     [Insights]     [Studio]  │  ← Material 3 Navigation Bar (64dp)
└─────────────────────────────────────────────────────────┘
          ▲  Tap body OR Drag Up (1:1 live morph)  │
          │  Predictive Back OR Drag Down          ▼
┌─────────────────────────────────────────────────────────┐
│                        ━━━━━                            │  ← Subtle drag indicator (36×4dp)
│   ╭──────────────────────╮                   [🌙] [🎛]  │  ← Subject+Tag Pill | OLED Dim, Face
│   │ ● Organic Chem · Ch4 │                              │
│   ╰──────────────────────╯                              │
│                                                         │
│                                                         │
│                      01:24:09                           │  ← Shared Element live tnum digits
│                  Today · 04:32:18                       │    (never restarts, never flickers)
│              [ Focus 2/4 · 10:51 left ]                 │
│                                                         │
│                                                         │
│            [ ⇄ ]        (  ⏸  )        [ ■ ]            │  ← Switch Tag | Primary Pause | Hold Stop
└─────────────────────────────────────────────────────────┘
```

#### Capsule State Machine (4 Exact States)
1. **`Hidden`:** No active or paused session. Capsule exits downward (`translateY +24dp`, `scale 0.92`, `alpha 0`, `SpringSnappy`), freeing full viewport height for scrolling lists.
2. **`CompactRunning`:**
   - Leading (`16dp` start padding): `8dp` live dot in active subject's color (subtle slow opacity breath `0.65 ↔ 1.0` at `0.35Hz` — disabled under Reduced Motion) + Subject Title (`TitleRow`, single line ellipsis) + tiny mode badge if Pomodoro/Countdown (`P2`).
   - Trailing: Live tabular digits (`TimerRowCompact`, `"tnum, lnum"`) + `48×48dp` touch-target circular button (`36dp` visual circle, `accentContainer` fill) showing Pause icon (`⏸`).
3. **`CompactPaused`:**
   - Subtle border shift to `statePaused` at `35%` alpha; live dot turns solid amber with static `"Paused"` sub-label (`CaptionData`); trailing shows compact Stop/Save icon (`■`, `44dp` visual hit-extended to `48dp`) + Play Resume circle (`▶`, `accentPrimary` fill).
4. **`ExpandedFocus`:**
   - Full-screen immersive viewport (`surfaceGround` or Pure OLED `#000000`) sharing 4 continuous elements via `SharedTransitionLayout`:
     1. `sharedBounds("timer_container")` — morphs pill `56dp` (`28dp` radius) ↔ full screen (`0dp` radius).
     2. `sharedElement("timer_digits")` — morphs live ticking `16sp` numerals ↔ `60sp` hero clock continuously.
     3. `sharedElement("timer_subject")` — morphs subject dot + title into top focus pill.
     4. `sharedElement("timer_primary_action")` — morphs trailing `36dp` Pause circle ↔ `68dp` bottom-center primary Pause/Play button.

---

## 4. Screen-by-Screen Blueprints

### 4.1 Today / Timer Home (`Today`)

**Primary Job:** Start or switch a subject timer in **<1 second and 1 tap** on cold start; maintain immediate awareness of today's cumulative progress, D-Day goal, and tasks.

```
┌─────────────────────────────────────────────────────────┐
│  Thu, Oct 14                  [D-42 Finals]      [ + ]  │  ← Top Bar (56dp, transparent over scroll)
├─────────────────────────────────────────────────────────┤
│                                                         │
│  04:32:18                                   75% · 6h 00 │  ← TimerTodayTotal (40sp tnum) + Goal meta
│  ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━░░░░░░░░░           │  ← 4dp rounded segmented progress bar (by subject!)
│                                                         │
│  ╭────────────┬────────────┬────────────┬───────────────╮ │
│  │ Stopwatch  │  Pomodoro  │ Countdown  │ Flowmodoro*   │ │  ← Mode Selector (36dp pill; *Flowmodoro in v1.5)
│  ╰────────────┴────────────┴────────────┴───────────────╯ │
│                                                         │
│  Subjects                                     4 active  │  ← TitleSection + count (NO eyebrow above!)
│  ╭─────────────────────────────────────────────────╮    │
│  │ ( ⏸ )  Organic Chemistry              01:45:12  │    │  ← Active Row: subtle 10% subject tint
│  │        Ch.4 Reaction Mechanisms                 │    │    48×48dp Play/Pause hit target
│  ├─────────────────────────────────────────────────┤    │  ← 0.5dp inset hairline (start 72dp)
│  │ ( ▶ )  Linear Algebra                 01:18:40  │    │
│  │        Eigenvalues · Set 3                      │    │
│  ├─────────────────────────────────────────────────┤    │
│  │ ( ▶ )  Algorithms & DS                01:28:26  │    │
│  ├─────────────────────────────────────────────────┤    │
│  │ ( ▶ )  English Reading                00:00:00  │    │
│  ╰─────────────────────────────────────────────────╯    │
│                                                         │
│  Today's Tasks  (3/5)                             [ + ] │  ← Collapsible inline checklist (no modal)
│  ╭─────────────────────────────────────────────────╮    │
│  │  ○  Finish Problem Set 4  · Linear Alg    [ ▶ ] │    │  ← 1-tap start timer directly for a task!
│  │  ✓  Read Ch.4 notes       · Organic Chem        │    │
│  ╰─────────────────────────────────────────────────╯    │
│  [ Floating Active-Timer Capsule docks here ]           │
└─────────────────────────────────────────────────────────┘
```

**Concrete Component & Interaction Specs:**
- **Daily Progress Bar:** Multi-segment `4dp` tall rounded bar where each segment is colored by the proportion of subjects studied today (instant visual reflection of subject balance without taking a whole chart's space).
- **Custom Day-Reset Indicator:** Default reset is **`00:00` midnight (`day_reset_minutes = 0`)**, where no extra chip is needed. When a late-night studier configures a custom reset hour (`00:30–06:00` in 30m steps, e.g., `04:00 AM`), a quiet chip (`Oct 14 · resets 4:00 AM`) appears next to the date ONLY between `00:00` and their configured reset hour so they always trust which logical day holds the session.
- **Mode Selector:** Ships with **`Stopwatch | Pomodoro | Countdown`** in `v1.0` and adds **`Flowmodoro (v1.5)`** in `v1.5`. Tapping `Pomodoro`, `Countdown`, or `Flowmodoro (v1.5)` slides the active indicator pill via `SpringSnappy` and reveals a compact inline 1-line parameter strip (`25m focus · 5m break · 4 rounds · Edit` or `45m countdown · Edit`) directly below the selector — zero modal required.
- **Subject Switching While Running:** Tapping `( ▶ )` on `Linear Algebra` while `Organic Chemistry` is ticking executes **instant atomic switch** (commits Organic Chemistry segment, starts Linear Algebra on the exact same monotonic timestamp, fires `PRIMITIVE_CLICK`, updates Active Capsule, shows subtle non-blocking Undo Snackbar for `4s`: `"Switched to Linear Algebra · Undo"`).
- **Empty / First-Run State:** Never show a blank screen with "No subjects yet." Pre-populate 3 editable starter subjects (`Deep Focus`, `Reading`, `Problem Solving`) with a crisp inline prompt banner at top: `"Tap Play to start immediately, or customize your subjects below."` Banner dismisses automatically on first completed session.
- **Bottom List Padding:** Dynamically adds `76dp` extra bottom content padding whenever the Active-Timer Capsule is visible so the final task/subject is never occluded behind the capsule.

---

### 4.2 Active Focus Mode (with Burn-in-Safe OLED Dim State)

**Primary Job:** Protect sustained concentration for 30 minutes to 4+ hours with zero visual jitter, effortless glanceability, and hardware-safe OLED efficiency.

**5 Canonical Timer Face Styles** (synced with `01-product-spec.md` & `04-analytics-themes.md`, switched live via the top-right `🎛` sheet without pausing the timer):
1. **Swiss Minimalist *(Default · v1.0)*:** Ultra-clean large `TimerFocusHero` (`60sp` portrait / `92sp` landscape) centered on generous negative space, optional subtle hairline minute progress rule beneath.
2. **Chronometer Ring *(v1.0)*:** Precision circular Canvas dial (`240dp` diameter, `60` subtle radial tick marks at `12%` opacity, smooth sweeping subject-colored progress arc for Pomodoro/Countdown or 60-minute revolution sweep for Stopwatch, tabular digits centered inside).
3. **Calm OLED Dim *(v1.0)*:** Pure `#000000` canvas, thin-weight low-luminance numerals controlled by `dimTextLuminance` (`0.15–0.45`, default `0.28`), zero peripheral controls.
4. **Mechanical Split-Flap *(v1.5)*:** Restrained tactile split-flap digit cards (`surfaceLevel1`, `0.5.dp` horizontal split seam, crisp spring-damped `rotationX` flip only on the digit that actually changes — degrades cleanly to instant opacity cross-fade under Reduced Motion).
5. **Editorial Vertical *(v1.5)*:** Bold stacked vertical `HH` / `MM` / `SS` typographic column optimized for portrait desk stands with oversized tabular legibility from arm's length.

**Portrait vs. Landscape Desk-Clock Adaptation:**
- Rotating the device into **Landscape** automatically suppresses peripheral headers and scales the active timer face to `TimerDeskHero` (`84–96sp` auto-fit), shifting controls into a clean trailing vertical rail (`Pause`, `Dim`, `Face`, `Stop`) that auto-fades to `0%` opacity after `4s` of idle touch (single tap reveals controls for `4s`).
- **Keep Screen On:** Respects user preference (`Keep awake while Focus Mode open` ON by default when plugged in or toggled per-session; never forces max brightness).

#### Burn-in-Safe OLED Dim State Spec
Designed specifically for students who prop their OLED phone on a desk for hours:
- **Entry:** Auto-engages after configurable inactivity (`autoDimAfterSeconds`: `Off / 30s / 60s / 2m`, default **`60s`** in Focus Mode) OR manually via the `🌙` Moon toggle.
- **Transition & Luminance Control:** Smooth `450ms` ease-out (zero jarring brightness flash): background eases to pure `#000000`, secondary controls fade to `0%`, window brightness optionally dims smoothly via `WindowManager.LayoutParams.screenBrightness` (`0.08f` floor, never overrides system brightness permanently — restores cleanly on exit), and foreground clock intensity follows the user's **`dimTextLuminance` slider (`0.15–0.45`, default `0.28`)** in calm cool-neutral monochrome or optional **Night Amber (`#7A5428`)** for pitch-dark rooms.
- **Deterministic Anti-Burn-In Pixel Drift:**
  - Every `60 seconds` (locked to minute rollover so movement never coincides with rapid scanning), the entire clock + tiny subject caption shifts along a deterministic **12-point elliptical micro-orbit** within **`±12dp` X and `±16dp` Y** using an imperceptibly slow `2000ms` linear drift (`< 0.01dp/frame` — invisible to peripheral vision, zero vestibular trigger, yet guarantees no OLED sub-pixel stays illuminated in one static raster position for hours). Under Reduced Motion, slows to an invisible `1px` micro-step every `120s`.
  - Under `Calm OLED Dim`, optional `Hide Seconds` toggle reduces screen redraw frequency from `1Hz` to `1/60Hz` (once per minute!), cutting display + GPU power draw dramatically on LTPO 1–120Hz panels!
- **Safe Wake Interaction:** Tapping anywhere on the dimmed screen wakes the screen smoothly over `220ms` back to normal interactive luminance **and consumes that tap** so a sleepy tap never accidentally pauses or stops an active session.

---

### 4.3 Timeline & Planner (`Timeline`)

**Primary Job:** Give students YPT's iconic visual ownership of their 24-hour day (respecting late-night custom day-reset hours) alongside practical task planning and frictionless manual log editing.

```
┌─────────────────────────────────────────────────────────┐
│  October 2026 ▾                        [Today]  [ ⚙ ]   │  ← Tap month for calendar sheet
│   M    T    W    T    F    S    S                       │
│   12   13  [14]  15   16   17   18                      │  ← Horizontal 7-day strip (48dp cols)
│   ●    ●    ●    ○    ·    ·    ·                       │    Dot intensity reflects daily study
├─────────────────────────────────────────────────────────┤
│  ╭──────────────────────┬──────────────────────╮        │
│  │   24h Timeline       │   Planner & Todos    │        │  ← Segmented view switch
│  ╰──────────────────────┴──────────────────────╯        │
│                                                         │
│  [Timeline View — 00:00–24:00 (Default)]     [Grid ⊞]   │  ← Toggle Continuous Blocks ↔ 10-Min YPT Grid
│                                                         │
│  00:00 ────────────────────────────────────────────     │  ← Default midnight start (configurable 00:00–06:00)
│  08:00 ── ╭────────────────────────────────────╮        │
│           │ ● Organic Chemistry   08:15–09:42  │        │  ← Proportional height block
│  09:00 ── │   Ch.4 · 1h 27m (1 pause)          │        │    Tinted surface + 1dp subtle stroke
│           ╰────────────────────────────────────╯        │
│  10:00 ── ╭────────────────────────────────────╮        │
│           │ ● Linear Algebra      10:05–11:23  │        │
│  11:00 ── ╰────────────────────────────────────╯        │
│  12:00 ── ━━●━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━         │  ← Live "Now" indicator line (accent)
│  ...                                                    │
│  23:00 ────────────────────────────────────────────     │  ← When custom reset > 00:00 (e.g. 04:00), renders
│                                              [ + Log ]  │    04:00→03:59 w/ dashed 00:00 Midnight (+1d) line
└─────────────────────────────────────────────────────────┘
```

**Key UX Details:**
- **Two Native Visual Modes (1-tap toggle in sub-header):**
  1. **Zoomable Continuous Timeline (Default):** Pinch-to-zoom vertically between `36dp/hr` (full 24h overview on one screen) and `120dp/hr` (15-min precision). Pause gaps inside a session render as subtle hatched/hollow notches inside the block so focus fragmentation is visible at a glance.
  2. **10-Minute YPT Color-Block Grid (`Grid ⊞`):** Compact `24 rows × 6 columns` (each cell = 10 minutes, `24h` visible simultaneously with zero scrolling) colored by dominant subject per 10-min bucket — preserving YPT's most beloved daily-proof visual at crisp native Canvas sharpness, plus 1-tap shareable clean image export!
- **Session Inspection & Editing Sheet:** Tapping any study block opens a `48%` bottom sheet anchored with:
  - Subject color dot, subject/tag switcher, exact start–end range (`08:15:10 – 09:42:22`), net study time vs. paused duration breakdown.
  - Inline actions: **Edit Times** (tactile wheel pickers with haptic detents), **Split Session**, **Add Note**, **Delete** (with Undo Snackbar — no jarring confirmation unless deleting multi-hour verified log, or immediate soft-delete with `5s` Undo).
- **Planner & Todos Sub-View:** Grouped by Subject or Priority; each task displays optional estimated duration (`45m`), completion checkbox (`48dp` target), and a trailing **`( ▶ )` Start Timer** button that immediately kicks off a tracked session linked to that subject + task tag.

---

### 4.4 Analytics Hub (`Insights`)

**Primary Job:** Deliver fast (`<50ms` query-to-frame via precomputed rollups), 100% deterministic, zero-AI study intelligence through tactile, interactive high-FPS Canvas charts. *(Data structures & math formulas align directly with `04-analytics-themes.md`.)*

```
┌─────────────────────────────────────────────────────────┐
│  Insights                                  [Filter] [↗] │  ← Filter by single Subject | Export CSV/JSON
│  ╭────────┬────────┬────────┬────────╮                  │
│  │  Day   │  Week  │ Month  │  Year  │                  │  ← Sticky Period Control
│  ╰────────┴────────┴────────┴────────╯                  │
│          ‹   Oct 12 – Oct 18, 2026   ›                  │  ← Date Range Stepper (48dp arrows)
├─────────────────────────────────────────────────────────┤
│  34h 18m                   Avg 4h 54m/day  +14% vs 7d   │  ← Clean Editorial Headline Strip (tnum)
│                                                         │
│  [ Floating Scrub Tooltip — appears cleanly on touch ]  │
│  ┌───────────────────────────────────────────────────┐  │
│  │ 6h ┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄┄ Goal 6h 00 │  │  ← High-FPS Custom Canvas Chart
│  │       ██          ██                              │  │    Stacked Subject Bars + Target Line
│  │   ██  ██  ██      ██  ██                          │  │    1:1 Touch Scrubbing + Haptic Ticks
│  │   ██  ██  ██  ██  ██  ██  ██                      │  │
│  │    M   T   W   T   F   S   S                      │  │
│  └───────────────────────────────────────────────────┘  │
│                                                         │
│  Focus Quality  (v1.0)                                  │
│  Median 42m  ·  Longest 1h 38m  ·  1.1 p/h  ·  DWR 74%  │  ← Deterministic Fragmentation Telemetry (v1.0)
│  [ Histogram (v1.5): <10|10-20|20-30|30-45|45-60|60-90|90+ ]
│                                                         │
│  Peak Focus Matrix — 24×7 Hour × Weekday  (v1.5)        │  ← 24×7 Circadian Heatmap Canvas (v1.5)
│  Mon ░░░▓▓██▓▓░░░░   Tue ░░▓▓███▓░░░░  ...              │    Touch any cell for exact avg mins/hr
│                                                         │
│  D-Day Pacing  (v1.0 Pace · v1.5 Burn-Up Envelope)      │
│  Finals (D-42)  ·  118h / 260h logged                   │
│  Need 3h 23m/day  ·  14d avg 3h 50m/day  [ On Track ]   │  ← Mathematical pace (v1.0) + Burn-Up chart (v1.5)
│                                                         │
│  Subject Breakdown  (v1.0 · Drift Trend in v1.5)        │
│  ● Organic Chemistry     12h 40m   37%   14 sessions  › │  ← Tap row to filter entire Insights view!
│  ● Linear Algebra         9h 15m   27%   11 sessions  › │
│  ● Algorithms & DS        7h 50m   23%    9 sessions  › │
└─────────────────────────────────────────────────────────┘
```

**Phasing & Interactive Canvas Specifications:**
- **v1.0 Core Telemetry:** Period KPIs + Rolling 7d/30d Momentum delta, Primary Interactive Canvas Chart (Daily/Weekly/Monthly stacked bars, Yearly Contribution Heatmap, Daily Progress Rings), Focus Quality strip (`Median`, `Longest`, `Pauses/hr`, `DWR >=25m/45m`), D-Day simple daily-pace readout, and clickable Subject Breakdown.
- **v1.5 Expanded Telemetry `(v1.5)`:** 7-bin Session-Length Distribution Histogram (`<10m`, `10–20m`, `20–30m`, `30–45m`, `45–60m`, `60–90m`, `90m+`), `24×7` Circadian Peak-Focus Matrix (hour-of-day × weekday), full D-Day Burn-Up Forecast Envelope chart, and Subject Balance/Drift trend panel.
- **Zero-Occlusion Touch Scrubbing:** When the user presses and drags horizontally on any Canvas chart (Daily Bars, Rolling Trend Line, Histogram, or Circadian Matrix):
  - A `1.dp` vertical hairline crosses the selected bucket; non-selected bars dim softly to `38%` alpha so the active bar pops effortlessly.
  - The inspection tooltip anchors **above the chart's top edge** (or dynamically left/right away from the finger X coordinate) so the thumb NEVER covers the readout.
  - Moving across discrete buckets fires `PRIMITIVE_LOW_TICK` (throttled to `>=24ms` minimum interval).
- **Period Transitions:** Switching `Day ↔ Week ↔ Month ↔ Year` cross-fades & smoothly morphs bar heights via `SpringSnappy` (`300ms` max settle) without blocking taps on the stepper.
- **Subject Filter Mode:** Tapping any subject in `Subject Breakdown` (or the top-right Filter chip) pins a removable colored filter chip beneath the period control (`Filtered: Organic Chemistry ×`) and recalculates every chart, circadian heatmap, and focus-quality stat strictly for that subject.
- **Low-Data / Empty States:**
  - Zero logs in selected range: Shows empty baseline chart grid with subtle center note (`"No study sessions recorded Oct 12–18"`) and direct link to jump back to the most recent active week.
  - Rolling 30-day trend or Circadian Matrix with `<3 days` of data: Renders real partial data honestly alongside a calm caption (`"3+ days needed for reliable peak-hour patterns"`).

---

### 4.5 Theme Studio (`Studio` → Appearance & Themes)

**Primary Job:** Deliver rich, YPT-surpassing visual customization with **live 120fps preview**, strict WCAG contrast guardrails, and effortless `.mottheme.json` / `MOT1:` text-code sharing (`v1.0`) + Wallpaper & QR sharing (`v1.5`) — while keeping every preset tasteful and legible.

```
┌─────────────────────────────────────────────────────────┐
│  ← Theme Studio                  [Reset]  [Share] [Save]│
├─────────────────────────────────────────────────────────┤
│  ┌───────────────────────────────────────────────────┐  │
│  │  LIVE MINI-PREVIEW (42% height, interactive!)     │  │
│  │  ┌─────────────────────────────────────────────┐  │  │
│  │  │ 04:32:18   75%     ● Organic Chem  01:45:12 │  │  │  ← Real Compose components scaled cleanly
│  │  │ ━━━━━━━━━━░░░      ╭─────────────────────╮  │  │  │    Swipe preview: Today | Focus | Insights
│  │  │                    │ ● Org Chem 01:24 ⏸ │  │  │  │
│  │  └─────────────────────────────────────────────┘  │  │
│  │            • ○ ○   [ Contrast AA 9.2:1 ✓ ]        │  │  ← Live WCAG contrast verification badge!
│  └───────────────────────────────────────────────────┘  │
├─────────────────────────────────────────────────────────┤
│  [ Presets ] [ Surfaces ] [ Colors ] [ Type ] [ Clock ] │  ← 5 canonical category tabs (synced w/ 04)
│                                                         │
│  • Presets:  [Obsidian Studio] [Alabaster Paper]        │  ← 6 canonical starter themes (v1.0)
│              [Kyoto Washi]     [Braun 1968]             │    + Share/Import (.mottheme.json & MOT1:
│              [Midnight Library][Nordic Frost]           │      text code in v1.0; QR scan/gen v1.5)
│  • Surfaces: Mode (System/Dark/Light) · Pure OLED [Sw]  │
│              Frosted Glass Blur (<=20dp) ──●──  65%     │  ← Slider with haptic detents (0/50/100%)
│              Corner Radius   [Sharp 8] [Bal 16] [Soft24]│
│              Density         [Compact] [Std] [Relaxed]  │
│              Wallpaper + Smart Legibility Scrim (v1.5)  │  ← Deferred to v1.5 (gallery + accent extract)
│  • Colors:   Accent Hue      ● ● ● ● ● ● [Custom OKLCH] │
│              12-Slot OKLCH Subject Palette + Auto-Fix   │  ← Live WCAG AA guard + CVD Hatching (v1.5)
│              Material You [Off | Accent Only | Full]    │  ← Dynamic Color opt-in (baseline on minSdk 31, v1.0)
│  • Type:     Pairing [System | Swiss | Editorial | Mono]│  ← 4 CJK-friendly tabular typography pairings
│  • Clock:    v1.0 [Swiss] [Ring] [Calm OLED]            │
│              v1.5 [Split-Flap] [Editorial Vertical]     │
│              Show Seconds [Sw] · OLED Dim Lum ──●── 28% │  ← dimTextLuminance (0.15–0.45, default 0.28)
└─────────────────────────────────────────────────────────┘
```

**UX Craft Guardrails & Phasing:**
- **v1.0 Core Live Studio vs. v1.5 Enhancements:** `v1.0` ships all 6 canonical starter themes, full surface/color/type editing across the 5 tabs (`Presets`, `Surfaces`, `Colors`, `Type`, `Clock`), 3 v1.0 clock faces (*Swiss Minimalist*, *Chronometer Ring*, *Calm OLED Dim*), Material You opt-in, live WCAG AA contrast badge, and `.mottheme.json` + `MOT1:` text-code export/import. `v1.5` adds Gallery Wallpaper + Smart Legibility Scrim (`Surfaces`), QR code generation/scanning (`Presets`), CVD-safe chart hatching (`Colors`), and *Mechanical Split-Flap* & *Editorial Vertical* faces (`Clock`).
- **Zero Slop / Anti-Illegibility Guard:** If a user picks a manual accent color (or v1.5 wallpaper) whose contrast against `surfaceGround` drops below `4.5:1`, the preview badge transitions smoothly to amber (`"Low contrast 3.1:1 · Auto-fix"`) — tapping `Auto-fix` adjusts only OKLCH lightness (preserving the user's chosen hue!) until `>=4.5:1` is restored.
- **Instant Live Updates Without Lag:** Preview state updates in-memory Compose `State` (`CompositionLocalProvider`) at 120fps; disk write to Room/DataStore happens ONLY on `Save` or debounced `300ms` after slider release.
- **Theme Import Preview:** Pasting a `MOT1:` code / opening a `.mottheme.json` file (or scanning a QR code in `v1.5`) opens directly in the Live Preview in `"Previewing imported theme"` state so the user verifies it safely before tapping `Apply` (never blindly overwrites their saved theme).

---

### 4.6 Home Screen Widgets (Jetpack Glance) & Ongoing Live Notification

#### Jetpack Glance Home Screen Widgets
All widgets inherit the user's active Theme Studio palette (or opt-in Material You wallpaper tinting), enforce `tnum` numerals, and respect `>=48dp` interactive zones.

1. **`2×1` Compact Timer Pill *(v1.0 — Quick Trigger)*:**
   - Rounded capsule container matching launcher corner radius (`24–28dp`).
   - Left: Active/last-used Subject color dot + Subject name + native `Chronometer` ticking live (zero polling wakeups!).
   - Right: `48×48dp` circular Play/Pause button that triggers the Foreground Timer Service directly via PendingIntent **without forcing a full Activity launch**.
2. **`4×2` Today Command Center *(v1.0)*:**
   - Top row: Today's total (`04:32`) + Goal percentage pill + D-Day badge (`D-42`).
   - Progress bar: Thin segmented subject color bar.
   - Bottom grid: Top 3–4 pinned subjects as compact tonal buttons (`Subject Name + Today Time + ▶/⏸` toggle) — 1-tap timer switching straight from the Android home screen.
3. **`4×2` / `4×3` Consistency & Heatmap Widget *(v1.5)*:**
   - Displays either a crisp 7-day stacked bar preview (`4×2`) or a 10-week Contribution Heatmap (`4×3`) pre-rendered to a crisp theme-aware bitmap on session commit (zero widget CPU drain). Tapping opens `Insights` directly.

#### Ongoing Live Notification (Android Status Bar, Shade & Lock Screen)
Built on native `NotificationCompat` + `Notification.CATEGORY_STOPWATCH` + `setOngoing(true)` + `setOnlyAlertOnce(true)` + Android 16 Live Update / Promoted Ongoing Notification API (`Notification.Builder.setRequestPromotedOngoing(true)` when supported):
- **Android 16 Live Update Compliance (CRITICAL):** Use **`setColor(subjectColor)`** for the accent tint and **explicitly FORBID `setColorized(true)` and custom `RemoteViews`** — Android 16 disqualifies colorized or custom-layout notifications from `setRequestPromotedOngoing(true)` status-bar chip promotion!
- **Status Bar Chip (Android 16+):** Compact promoted pill in status bar showing subject icon + live ticking `01:24`.
- **Notification Shade & Lock Screen Layout:**
  - **Color Accent:** `setColor(subjectColor)` (standard template, never `setColorized(true)`).
  - **Title:** `Organic Chemistry · Ch.4` (or `Paused · Organic Chemistry`).
  - **Chronometer:** Native Android `setUsesChronometer(true)` / `setChronometerCountDown(true/false)` so SystemUI ticks every second in hardware with **zero app process wakeups**.
  - **Subtext:** `Today: 4h 32m` (or Pomodoro phase `Focus 2/4`).
  - **Action Buttons (Max 2, crisp & unmistakable):**
    - While Running: **`Pause`** · **`Stop & Save`**
    - While Paused: **`Resume`** · **`Stop & Save`**
  - **Tap Body:** Launches directly into **Active Focus Mode** with instant shared/fade transition (`FLAG_ACTIVITY_SINGLE_TOP`).

---

## 5. Fluid Motion & Spring Specification

### 5.1 Motion Thesis
- **Focal Authored Moment:** The continuous, interruptible shared-bounds morph between the **Active-Timer Capsule** and **Active Focus Mode** — including live drag-to-expand, drag-to-collapse, and Predictive Back integration.
- **Routine Transitions (Operate Discipline):** Fast (`150–250ms` perceived settle), critically damped (`dampingRatio = 1.0f`, zero frivolous bounce), zero page-load choreography on cold start.
- **Physics Rule:** Bounce (`dampingRatio < 1.0f`) is earned **ONLY** when the user imparted physical momentum (a flick, drag release, reorder drop, or mechanical flip) — never on a simple button tap or fade-in.

### 5.2 Exact Spring Physics Token Table (Jetpack Compose ↔ Apple Equivalent)

Conversion between Apple `(dampingRatio ζ, response T)` and Jetpack Compose `spring(dampingRatio, stiffness)` (unit mass $m = 1$):

$$\omega_n = \frac{2\pi}{T}, \qquad \text{stiffness } k = \omega_n^2 = \left(\frac{2\pi}{T}\right)^2$$

| Motion Token | Use Cases | Compose `dampingRatio` | Compose `stiffness` | Apple Equivalent `(damping, response)` | Perceived Settle |
|---|---|---:|---:|---|---:|
| **`SpringPress`** | Touch-down scale (`1.0 → 0.95`), instant tactile acknowledgment | `1.0f` *(NoBouncy)* | `1600f` | `(1.0, 0.16s)` | ~110ms |
| **`SpringSnappy`** | Press release, segmented pill slide, toggle state, chip selection, hold-cancel snap-back | `1.0f` *(NoBouncy)* | `1200f` | `(1.0, 0.18s)` | ~140ms |
| **`SpringSpatialTap`** | Button-triggered Capsule ↔ Focus Mode morph, card/section expand, dialog/popover enter | `1.0f` *(NoBouncy)* | `420f` | `(1.0, 0.31s)` | ~280ms |
| **`SpringSpatialFlick`** | Gesture-released Capsule ↔ Focus Mode morph (carries thumb momentum!) | `0.86f` | `380f` | `(0.86, 0.32s)` | ~330ms |
| **`SpringSheetTap`** | Programmatic Bottom Sheet open / dismiss via button | `1.0f` *(NoBouncy)* | `460f` | `(1.0, 0.29s)` | ~260ms |
| **`SpringSheetFlick`** | Gesture-flung Bottom Sheet settling to detent (`48%` / `92%`) | `0.82f` | `440f` | `(0.82, 0.30s)` | ~310ms |
| **`SpringDetent`** | Drag-to-reorder drop, mechanical flip digit settle, dial detent snap | `0.78f` | `550f` | `(0.78, 0.27s)` | ~290ms |
| **`SpringExitFast`** | Outgoing overlays, dismissing tooltips, snackbar exit | `1.0f` *(NoBouncy)* | `1400f` | `(1.0, 0.17s)` | ~130ms |

*(Opacity and color-tint transitions use crisp exponential deceleration `CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)` over `150–220ms`, never bouncy springs, because alpha/color overshoot clips unnaturally at `0f`/`1f`.)*

### 5.3 Two-Phase Gesture Physics, Momentum Projection & Interruptibility

Every draggable surface (Active-Timer Capsule, Bottom Sheets, Drag-to-Reorder rows, Timeline scrubbers) strictly obeys the **Track / Release Split**:

1. **TRACK PHASE (Finger Down):**
   - Zero springs, zero easing curves, zero Compose `remember { mutableStateOf(...) }` triggering full-tree recomposition on `pointerInput` moves!
   - Write directly to an `Animatable<Float>` via `snapTo(newValue)` and read inside `Modifier.graphicsLayer { translationY = offset.value }` (executes purely in Draw/Composite phase at 120Hz).
   - **Grab-Offset Fidelity:** Record exact pointer grab offset on `ACTION_DOWN`; never snap the element center under the finger.
   - **Rubber-Banding Past Boundaries:** When dragging past a hard bound (e.g., pulling a running Capsule downward or over-dragging a sheet above `92%`), apply progressive resistance:
     ```kotlin
     fun rubberBand(overshootPx: Float, dimensionPx: Float, c: Float = 0.55f): Float {
         return (overshootPx * dimensionPx * c) / (dimensionPx + c * kotlin.math.abs(overshootPx))
     }
     ```
   - **Linked Derived Properties:** Scrim alpha, underlying screen scale (`1.0f → 0.94f`), and corner radius (`28.dp → 0.dp`) are derived purely as pure functions of the single `progress` float (`0f..1f`) so interrupting or reversing mid-flight keeps every layer locked in perfect unison.

2. **RELEASE PHASE (Finger Up):**
   - Track velocity with Compose's `VelocityTracker` across the final pointer samples.
   - **Exponential Momentum Projection (Apple Fluid Interfaces Formula):** Decide the destination from where the gesture is *headed*, not merely where the finger lifted:
     ```kotlin
     // decelRate = 0.998f for sheets/full-screen morphs; 0.992f for tighter capsules
     fun projectEndpoint(currentPx: Float, velocityPxPerSec: Float, decelRate: Float = 0.998f): Float {
         val projectedDelta = (velocityPxPerSec / 1000f) * decelRate / (1f - decelRate)
         return currentPx + projectedDelta
     }
     ```
   - Choose the nearest valid snap point (`targetPx`) to `projectedEndpoint`, then hand off exact release velocity directly into the spring:
     ```kotlin
     offsetAnimatable.animateTo(
         targetValue = targetPx,
         animationSpec = if (abs(velocityPxPerSec) > 300f) SpringSheetFlick else SpringSheetTap,
         initialVelocity = velocityPxPerSec
     )
     ```

3. **INTERRUPTIBILITY CONTRACT:**
   - Never gate input behind `isAnimating` booleans.
   - If the user grabs a closing sheet or collapsing Focus Mode mid-flight, `offsetAnimatable.stop()` captures the exact live presentation value and enters Track Phase immediately; releasing again re-seeds the spring with the new gesture velocity (zero "brick wall" velocity discontinuities).
   - Any 2D drag (e.g., floating desk-mode controls or timeline pan) uses two independent `Animatable` instances (`x`, `y`) so independent axis velocities never desync.

### 5.4 Shared-Element Morph Choreography (`Capsule ↔ Focus Mode`)

| Visual Layer | `progress = 0.0` (Capsule) | Mid-Flight (`0.0 → 1.0`, driven by spring or finger) | `progress = 1.0` (Focus Mode) |
|---|---|---|---|
| **Container Bounds** | `w = min(screenW - 32dp, 360dp)`, `h = 56dp`, `bottom = navBar + 10dp` | Smooth `SharedBounds` interpolation; corner radius `28.dp → 0.dp` | Full edge-to-edge viewport (`0, 0, screenW, screenH`) |
| **Underlying Tab Content** | `scale = 1.0f`, `alpha = 1.0f`, `cornerRadius = 0dp` | Scales gently back (`1.0f → 0.94f`), dims via scrim (`0f → 0.48f`), subtle rounded mask (`0dp → 24dp`) | Covered (`alpha = 0f` at settle so GPU skips overdraw!) |
| **Bottom Navigation Bar** | Visible (`translationY = 0dp`) | Translates down smoothly (`0dp → +64dp`) and fades (`1f → 0f`) across `progress 0.0..0.35` | Offscreen / hidden |
| **Live Tabular Clock** | `16sp` inside capsule trailing zone | Continuous transform scaling + position glide (zero text re-layout per frame: render at target resolution or smooth vector scale) | `60sp` centered hero instrument |
| **Focus Secondary Controls** | Hidden (`alpha = 0f`) | Fade + gentle `12dp` upward settle across `progress 0.55..1.0` (reverse exits rapidly across `1.0..0.75`!) | Full opacity & interactive |

### 5.5 Bottom Sheet Snap Points & Asymmetric Hold Gestures

**Standardized Bottom Sheet Architecture:**
- **Detents:** `Hidden (0%)`, `Peek / Half (48% viewport height)`, `Expanded (92% viewport height, clearing statusBarsPadding())`. Small contextual sheets (e.g., Mode Settings, Session Quick Actions) use `WrapContent` up to `60%` max height rather than empty half-screen voids.
- **Dismissal Condition:** Sheet dismisses when dragged past `40%` of its open height **OR** flung downward faster than `1200 dp/s` (projected endpoint passes `0%`).
- **Backdrop Scrim:** Opacity maps linearly from `0f` at `Hidden` to `0.48f` (dark) / `0.32f` (light) at `Peek` and holds steady through `Expanded`.

**Asymmetric Hold-to-Confirm Timing (Stop & Save Session):**
- **Hold Phase (`600ms` Hold-to-End, configurable; 1-tap if `<15s`):** Strictly **`LinearEasing`** progress arc! Time passes linearly; easing a hold indicator lies to the user about how much hold remains.
- **Cancel Phase (Early Release):** Instant, decisive snap-back via `SpringSnappy` (`~120ms`) — honest deliberation forward, instant forgiveness on cancel.

### 5.6 120Hz Frame Budget Enforcement (`8.33ms` Ceiling)
1. **Defer State Reads to Layout/Draw:** Inside animations and drags, pass lambda providers (`offset: () -> IntOffset`, `Modifier.graphicsLayer { ... }`) so Compose skips the Composition phase completely.
2. **Never Animate Layout-Thrashing Modifiers During Drags:** Animate `graphicsLayer { translationX/Y, scaleX/Y, alpha }` instead of `Modifier.padding()` or `Modifier.height()`.
3. **Stable Keys & Immutable UI Models:** Every `LazyColumn` (`Subjects`, `Timeline`, `Tasks`, `Theme Presets`) uses stable database IDs as `key` and `@Immutable` data classes (verified with Compose Compiler Metrics) to achieve zero jank frames during fast 120Hz flings.
4. **Stop Offscreen Loops:** The subtle running-dot breath pauses automatically via `LifecycleResumeEffect` when backgrounded or scrolled out of viewport.

### 5.7 Reduced Motion, Reduced Transparency & High Contrast Fallbacks

Read Android system `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` **plus** an explicit in-app Accessibility override (`Studio → Accessibility → Reduce Motion / Reduce Transparency`):

| Signal Active | Behavioral Adjustment |
|---|---|
| **Reduce Motion ON** (`animator_duration_scale == 0` or app toggle) | - Direct 1:1 finger tracking **stays** (user-driven motion never triggers vestibular mismatch).<br>- All bouncy springs clamp to `dampingRatio = 1.0f` (zero overshoot).<br>- Spatial slides, shared-element zoom morphs, and *Mechanical Split-Flap* (`v1.5`) rotations convert to crisp **`180ms` opacity cross-fades** (`fadeIn`/`fadeOut`).<br>- Underlying screen scale-down (`1.0 → 0.94`) disabled (`stays 1.0f`).<br>- Looping live-dot breath becomes a solid static indicator.<br>- OLED anti-burn-in drift slows to imperceptible `1px` micro-step every `120s` (hardware protection retained without visible movement). |
| **Reduce Transparency ON** | - Drops all `RenderEffect` blur immediately (`Tier C` solid `surfaceLevel2` + `1.dp` crisp outline).<br>- Wallpaper scrim forces high-opacity floor (`≥80%`). |
| **Light ↔ Dark Theme Switch** | - Never hard-cuts raw brightness instantaneously; cross-fades window surface tones smoothly over `220ms` to protect dark-adapted eyes at night. |

---

## 6. Tactile Haptic Grammar

### 6.1 Three Multimodal Rules
1. **Causality:** Fire haptics strictly on the physical causal boundary (finger down/commit, crossing a data bucket, hitting a snap detent) — never delayed after an animation finishes.
2. **Same-Frame Harmony:** Trigger haptic calls inside the exact Compose frame callback / pointer event that flips visual state (and optional subtle synthesized click sound if user enables Acoustic Feedback).
3. **Utility & Restraint:** Over-vibrating numbs perception and cheapens the app. Users can choose **`Crisp` (default)**, **`Subtle` (65% scaled amplitudes)**, or **`Off`**, and the engine always honors Android's system `HAPTIC_FEEDBACK_ENABLED` setting.

### 6.2 Motor-Capability Haptic Engine Architecture (`minSdk = 31`)

Because `minSdk = 31` (Android 12+) is locked, `VibratorManager` and the full `VibrationEffect.Composition` primitive API are unconditionally present on 100% of supported devices (no API 26–30 legacy compat branches needed). At startup, `HapticEngine` queries **hardware motor capability once** via `vibratorManager.defaultVibrator.areAllPrimitivesSupported(...)` and routes every `HapticEvent` across two crisp hardware tiers:

- **Tier 1 (LRA Motor with Primitive Support — Pixel, flagship Samsung/OnePlus/Xiaomi linear resonant actuators):** Full `VibrationEffect.Composition` waveforms (`PRIMITIVE_CLICK`, `PRIMITIVE_TICK`, `PRIMITIVE_LOW_TICK`, `PRIMITIVE_QUICK_RISE`, `PRIMITIVE_SLOW_RISE`, `PRIMITIVE_QUICK_FALL`, `PRIMITIVE_THUD`).
- **Tier 2 (Motor-Capability Fallback — partial-primitive or non-LRA/ERM Android 12+ devices):** Clean semantic `View.performHapticFeedback(HapticFeedbackConstants.*)` (`CONFIRM`, `REJECT`, `GESTURE_END` baseline on API 31+; `SEGMENT_TICK`, `SEGMENT_FREQUENT_TICK`, `TOGGLE_ON`, `TOGGLE_OFF`, `DRAG_START`, `GESTURE_THRESHOLD_ACTIVATE` on API 34+ with `CLOCK_TICK` / `CONTEXT_CLICK` / `LONG_PRESS` fallback — never long buzzing `VibrationEffect.createOneShot(50ms)` blasts!).

### 6.3 Complete Interaction-to-Haptic Mapping Table

| Interaction Event | Tactile Character | Tier 1: `VibrationEffect.Composition` (LRA Primitives) | Tier 2: Motor Fallback (`HapticFeedbackConstants`) | Cooldown / Rate Limit |
|---|---|---|---|---|
| **`TimerStart`** | Crisp upward ignition | `QUICK_RISE(0.45f)` → `+18ms` → `CLICK(0.85f)` | `CONFIRM` / `CONTEXT_CLICK` | None (discrete) |
| **`TimerPause`** | Soft grounded settle | `CLICK(0.55f)` → `+20ms` → `QUICK_FALL(0.40f)` | `TOGGLE_OFF` (API 34+) / `CLOCK_TICK` | None (discrete) |
| **`TimerStopCommit`** | Decisive final closure | `THUD(0.65f)` → `+35ms` → `CLICK(0.75f)` | `CONFIRM` | None (discrete) |
| **`SubjectTapSwitch`** | Crisp mechanical switch | `CLICK(0.60f)` | `CONTEXT_CLICK` | None (discrete) |
| **`ModeSegmentChange`** | Tight precision notch | `TICK(0.45f)` | `SEGMENT_TICK` (API 34+) / `CLOCK_TICK` | None |
| **`ChartScrubBucket`** | Micro-ratchet tick per day/hour cell | `LOW_TICK(0.35f)` (or `TICK(0.30f)` if `LOW_TICK` unsupported) | `SEGMENT_FREQUENT_TICK` (API 34+) / `CLOCK_TICK` | **Strict `>= 24ms` throttle** + fires only on bucket index change |
| **`SliderOrDialStep`** | Tactile wheel detent | `LOW_TICK(0.38f)` on minor steps; `CLICK(0.65f)` on major anchors (`0%`, `50%`, `100%`, `25m`, `50m`) | `SEGMENT_TICK` (API 34+) / `CLOCK_TICK` | **`>= 20ms` throttle** |
| **`GestureThresholdCross`** | Capsule/Sheet commit click | `TICK(0.50f)` on crossing commit threshold | `GESTURE_THRESHOLD_ACTIVATE` (API 34+) / `CLOCK_TICK` | Once per threshold crossing |
| **`SheetOrCapsuleSnap`** | Gentle magnetic landing | `THUD(0.32f)` (or `TICK(0.35f)`) | `GESTURE_END` | On settle only |
| **`ReorderLift / Swap / Drop`** | Physical pickup, slot click, drop | Lift: `QUICK_RISE(0.45f)` · Swap: `LOW_TICK(0.35f)` · Drop: `THUD(0.45f)` | `DRAG_START` (API 34+) / `LONG_PRESS` · `CLOCK_TICK` · `GESTURE_END` | Swap throttled `>= 30ms` |
| **`HoldProgress / Complete`** | Rising tension → release snap | Every `150ms` during hold: `LOW_TICK(0.22f → 0.50f)`; at 100%: `CLICK(0.85f)` | `CLOCK_TICK` → `CONFIRM` | Every `150ms` during hold |
| **`GoalOrPomodoroDone`** | Warm harmonic achievement | `SLOW_RISE(0.50f)` → `+40ms` → `CLICK(0.70f)` → `+70ms` → `CLICK(0.95f)` | `CONFIRM` | Once per phase/daily milestone |
| **`ActionRejected / Bound`** | Quiet double tap denial | `THUD(0.50f)` → `+45ms` → `THUD(0.35f)` | `REJECT` | Once per hit (`>= 250ms`) |

### 6.4 Haptic Anti-Patterns (Strictly Forbidden)
Never trigger haptics on:
- Every ticking second of an active stopwatch/countdown (drains battery and irritates users).
- Standard vertical list scrolling or fling momentum ticks.
- Switching bottom Navigation Bar tabs during routine browsing (optional ultra-light `CLOCK_TICK` only if explicitly enabled; off by default).
- Passive screen loads, skeleton reveals, or background database/sync saves.

---

## 7. Accessibility, Edge-to-Edge & Hardware Verification Protocol

Before any screen ships, verify every item below on **real physical Android hardware** (at least one 120Hz OLED phone and one tablet/foldable or resizable emulator):

### 7.1 TalkBack & Screen Reader Contract
- **Live Timer Announcement Rule (CRITICAL):** **NEVER** set `liveRegion = LiveRegionMode.Polite` on a 1Hz ticking clock — doing so makes TalkBack endlessly talk over itself every second! Instead, expose the clock as a focusable semantic node reading `"Organic Chemistry running, 1 hour 24 minutes"` on user focus, and trigger polite announcements ONLY on state transitions (`"Timer started"`, `"Timer paused at 42 minutes"`, `"Pomodoro break started"`).
- **Canvas Charts Accessibility:** Every custom Canvas chart (Timeline, Weekly Bars, Circadian Matrix, Heatmap) provides a `Modifier.semantics` virtual accessibility tree / summary fallback reading period total, peak day/hour, and keyboard/TalkBack step-through actions so blind and low-vision students get 100% of the deterministic insights.
- **Touch Target Floor:** Every interactive element meets **`>= 48×48dp`** hit area (extending compact visual icons via `minimumInteractiveComponentSize()` or invisible touch padding) with `>= 8dp` edge-to-edge gap between neighboring actions.

### 7.2 Edge-to-Edge Insets & IME Handling
- Enable `enableEdgeToEdge()` globally in `MainActivity`; paint `surfaceGround` completely behind transparent status bar and gesture navigation pill.
- Apply `WindowInsets.statusBars`, `WindowInsets.navigationBars`, `WindowInsets.displayCutout`, and `WindowInsets.ime` explicitly to scrolling content padding and bottom sheets so inputs (Add Subject, Task Notes, Theme Code Import) glide smoothly above the keyboard without clipping.

### 7.3 Real-Device QA Verification Matrix

| Check | Exact ADB / Device Verification Method | Acceptance Bar |
|---|---|---|
| **120Hz Frame Budget** | Developer Options → `Profile HWUI rendering` (On-screen bars) + Perfetto trace during Capsule morph, Timeline pinch-zoom, and Insights scrub. | 99th-percentile frame time **`< 8.33ms`** (zero red jank bars on 120Hz OLED). |
| **Dark / Light & OLED Pass** | `adb shell cmd uimode night yes` / `no` + Pure OLED toggle check in low-light room. | Zero raw-hex leaks, zero OLED purple scroll-smear on default *Obsidian Studio*, `>= 4.5:1` contrast everywhere. |
| **Font Scale Stress Pass** | `adb shell settings put system font_scale 1.3` and `1.5` (restore to `1.0` after). | Zero clipped subject names, zero wrapped `HH:MM:SS` clocks, zero overlapping buttons. |
| **Reduced Motion & Transparency** | `adb shell settings put global animator_duration_scale 0` + in-app Reduce Transparency ON. | Capsule ↔ Focus switches via clean cross-fade; zero stuck animations; all surfaces crisp & opaque. |
| **Adaptive Size Classes** | Test portrait phone, landscape Desk-Clock mode, Android Split-Screen multi-window, and tablet (`>= 840dp`) two-pane layout. | Zero stretched phone layouts; Navigation Rail activates at `>= 600dp`; Predictive Back works in every posture. |
| **Hardware Haptics & OLED Dim** | Run 15-min Focus Mode desk test on physical device; verify dim trigger, minute pixel shift, and wake-tap safety. | Haptics fire on exact visual frame; wake tap never pauses timer; Ongoing Notification ticks with zero wakeups. |
